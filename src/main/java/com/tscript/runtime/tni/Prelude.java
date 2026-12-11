package com.tscript.runtime.tni;

import com.tscript.compiler.impl.parse.TscriptParser;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * The Tscript prelude ({@value #RESOURCE}): the Tscript declarations of everything the
 * runtime implements natively, i.e. the builtin functions, the builtin types with their
 * constructors and methods and some internal types.
 * <p>
 * Native functions never declare their parameters in Java: the parameters and their
 * default values of builtins come from this file, those of native functions declared
 * in modules come from the module's native table. A native function implementation is
 * connected to its declaration in one of two ways:
 * <ul>
 *     <li>by {@link NativeFunction#bind(Parameters)}, used for builtin functions and the
 *     natives of modules, or</li>
 *     <li>by passing a {@link Ref} (e.g. {@code Prelude.ref("String.find")}) to the
 *     constructor of {@link NativeFunction}, used for methods of builtin types which
 *     are created per object.</li>
 * </ul>
 * Declarations are named by their qualified name: {@code print}, {@code String.find},
 * {@code String@constructor} or {@code internal.Thread.name}.
 */
public final class Prelude {

    public static final String RESOURCE = "tscript/prelude.tscript";

    /** The top level namespace whose declarations are no builtins. */
    public static final String INTERNAL = "internal";

    /** The suffix of the name of a constructor declaration, e.g. {@code String@constructor}. */
    public static final String CONSTRUCTOR = "@constructor";

    private Prelude() {
    }

    /**
     * Returns a lazy reference to the declaration with the given qualified name. The
     * prelude is read on the first access to {@link Ref#parameters()}, so references
     * can safely be created during class initialization of builtin types.
     */
    public static Ref ref(String qualifiedName) {
        return new Ref(qualifiedName);
    }

    /** The parameters of the declaration with the given qualified name. */
    public static Parameters parameters(String qualifiedName) {
        Parameters parameters = Holder.DECLARATIONS.parameters.get(qualifiedName);
        if (parameters == null)
            throw new IllegalStateException(RESOURCE + " declares no native '" + qualifiedName + "'");
        return parameters;
    }

    /** Whether the prelude declares a native with the given qualified name. */
    public static boolean declares(String qualifiedName) {
        return Holder.DECLARATIONS.parameters.containsKey(qualifiedName);
    }

    /** The names of the builtins (top level declarations) in declaration order. */
    public static List<String> builtinNames() {
        return Holder.DECLARATIONS.builtins;
    }

    /** The qualified names of all declared natives (functions and constructors). */
    public static Set<String> declaredNatives() {
        return Collections.unmodifiableSet(Holder.DECLARATIONS.parameters.keySet());
    }


    /**
     * A lazily resolved reference to a declaration of the prelude.
     */
    public static final class Ref {

        private final String qualifiedName;
        private volatile Parameters parameters;

        private Ref(String qualifiedName) {
            this.qualifiedName = Objects.requireNonNull(qualifiedName);
        }

        public String getQualifiedName() {
            return qualifiedName;
        }

        public Parameters parameters() {
            Parameters p = parameters;
            if (p == null) parameters = p = Prelude.parameters(qualifiedName);
            return p;
        }

        @Override
        public String toString() {
            return "Prelude.Ref<" + qualifiedName + ">";
        }
    }


    private static final class Holder {
        private static final Declarations DECLARATIONS = load();
    }

    private record Declarations(List<String> builtins, Map<String, Parameters> parameters) {
    }

    private static Declarations load() {
        try (InputStream in = Prelude.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null)
                throw new IllegalStateException("can not find " + RESOURCE + " on the class path");
            return read(in);
        }
        catch (IOException e) {
            throw new IllegalStateException("can not read " + RESOURCE, e);
        }
    }

    /**
     * Reads prelude declarations. Only the parser of the compiler is used, the prelude
     * is never compiled.
     */
    static Declarations read(InputStream in) {
        TCRootTree root;
        try {
            root = TscriptParser.getDefaultSetup(in).parseProgram();
        }
        catch (CompileException e) {
            throw new IllegalStateException(RESOURCE + ": " + e.getMessage(), e);
        }

        if (!root.imports.isEmpty())
            throw invalid(root.imports.get(0), "imports are not allowed");
        if (!root.statements.isEmpty())
            throw invalid(root.statements.get(0), "statements are not allowed");

        List<String> builtins = new ArrayList<>();
        Map<String, Parameters> parameters = new LinkedHashMap<>();

        for (TCDefinitionTree def : root.definitions) {
            if (def instanceof TCNamespaceTree namespace) {
                readNamespace(namespace.name, namespace, parameters);
                if (!namespace.name.equals(INTERNAL)) {
                    // a builtin namespace, e.g. math
                    if (builtins.contains(def.name))
                        throw invalid(def, "'" + def.name + "' is declared twice");
                    builtins.add(def.name);
                }
                continue;
            }
            readDeclaration("", def, parameters);
            if (builtins.contains(def.name))
                throw invalid(def, "'" + def.name + "' is declared twice");
            builtins.add(def.name);
        }

        return new Declarations(List.copyOf(builtins), Collections.unmodifiableMap(parameters));
    }

    private static void readNamespace(String prefix, TCNamespaceTree namespace, Map<String, Parameters> parameters) {
        if (!namespace.statements.isEmpty())
            throw invalid(namespace.statements.get(0), "statements are not allowed");
        for (TCTree tree : namespace.definitions) {
            if (tree instanceof TCNamespaceTree inner)
                readNamespace(prefix + "." + inner.name, inner, parameters);
            else if (tree instanceof TCDefinitionTree def)
                readDeclaration(prefix + ".", def, parameters);
            else
                throw invalid(tree, "only native declarations are allowed");
        }
    }

    private static void readDeclaration(String prefix, TCDefinitionTree def, Map<String, Parameters> parameters) {
        if (!def.modifiers.flags.contains(Modifier.NATIVE))
            throw invalid(def, "'" + def.name + "' must be declared native");

        if (def instanceof TCFunctionTree function) {
            put(parameters, prefix + function.name, toParameters(function.parameters), def);
        }
        else if (def instanceof TCClassTree clazz) {
            String typeName = prefix + clazz.name;
            for (TCTree member : clazz.members) {
                if (member instanceof TCConstructorTree constructor) {
                    if (!constructor.modifiers.flags.contains(Modifier.NATIVE))
                        throw invalid(member, "constructor of '" + typeName + "' must be declared native");
                    put(parameters, typeName + CONSTRUCTOR, toParameters(constructor.parameters), member);
                }
                else if (member instanceof TCFunctionTree method) {
                    if (!method.modifiers.flags.contains(Modifier.NATIVE))
                        throw invalid(member, "method '" + typeName + "." + method.name + "' must be declared native");
                    put(parameters, typeName + "." + method.name, toParameters(method.parameters), member);
                }
                else if (member instanceof TCVarDefsTree fields) {
                    // attributes created by the runtime, documented in the prelude
                    if (!fields.modifiers.flags.contains(Modifier.NATIVE))
                        throw invalid(member, "attributes of '" + typeName + "' must be declared native");
                }
                else if (member != null) {
                    throw invalid(member, "native classes may only contain native functions, a native constructor and attributes");
                }
            }
        }
        else {
            throw invalid(def, "only native functions and native classes are allowed");
        }
    }

    private static void put(Map<String, Parameters> parameters, String name, Parameters value, TCTree tree) {
        if (parameters.putIfAbsent(name, value) != null)
            throw invalid(tree, "'" + name + "' is declared twice");
    }

    private static Parameters toParameters(List<? extends TCParameterTree> trees) {
        Parameters parameters = Parameters.newInstance();
        Set<String> names = new HashSet<>();
        for (TCParameterTree tree : trees) {
            if (!names.add(tree.name))
                throw invalid(tree, "duplicate parameter '" + tree.name + "'");
            TObject defaultValue = tree.defaultValue == null ? null : toConstant(tree.defaultValue);
            parameters.add(tree.name, defaultValue);
        }
        return parameters;
    }

    private static TObject toConstant(TCExpressionTree tree) {
        if (tree instanceof TCIntegerTree i) return new TInteger(i.get());
        if (tree instanceof TCFloatTree f) return new TReal(f.get());
        if (tree instanceof TCStringTree s) return new TString(s.get());
        if (tree instanceof TCBooleanTree b) return TBoolean.of(b.get());
        if (tree instanceof TCNullTree) return Null.INSTANCE;
        if (tree instanceof TCSignTree sign && sign.isNegation) {
            if (sign.operand instanceof TCIntegerTree i) return new TInteger(-i.get());
            if (sign.operand instanceof TCFloatTree f) return new TReal(-f.get());
        }
        throw invalid(tree, "default values must be literals");
    }

    private static IllegalStateException invalid(TCTree tree, String message) {
        return new IllegalStateException(RESOURCE + " " + tree.getLocation() + ": " + message);
    }

}
