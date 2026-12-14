package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.GlobalVariable;
import com.tscript.compiler.impl.generation.compiled.instruction.*;
import com.tscript.compiler.impl.generation.gen.adapter.NamespaceClass;
import com.tscript.compiler.impl.generation.gen.adapter.ScriptMainFunc;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.Visibility;
import com.tscript.compiler.impl.utils.TCTreeScanner;
import com.tscript.compiler.source.tree.DefinitionTree;
import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.tree.StatementTree;
import com.tscript.compiler.source.tree.Tree;
import com.tscript.compiler.impl.utils.Symbol;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FileGenerator extends TCTreeScanner<Void, Void> {

    private final CompFile file = new CompFile();
    private final Context context = new Context(file);

    /**
     * The definitions that run before the imports: the functions and the classes that do not
     * depend on an import when they are defined. A module that is imported again while it is still
     * loading (modules that import each other) hands these out already.
     */
    private final List<Instruction> earlyInstructions = new ArrayList<>();

    /** The definitions that run after the imports: classes that need an imported name. */
    private final List<Instruction> preloadInstructions = new ArrayList<>();

    /** The classes whose definitions run before the imports. */
    private final Set<Symbol> earlyClasses = new HashSet<>();

    private TCTree.TCFunctionTree mainFunction = null;

    public CompFile getCompiled(){
        return file;
    }

    @Override
    public Void visitRoot(TCTree.TCRootTree node, Void unused) {
        file.moduleName = node.moduleName;
        if (file.moduleName == null)
            file.moduleName = "";


        registerGlobalVariables(node, file.getGlobalVariables());
        registerUseFlags(node, file.getGlobalVariables());

        for (TCTree.TCDefinitionTree def : node.definitions)
            def.accept(this, null);


        FunctionGenerator generator;
        if (mainFunction != null) {
            generator = new FunctionGenerator(context, mainFunction);
        }
        else {
            TCTree.TCFunctionTree mainFunc = new ScriptMainFunc(node.statements);
            generator = new FunctionGenerator(context, mainFunc);
        }
        generator.stackGrows();
        generator.stackShrinks();

        generator.addInstructions(earlyInstructions);

        ImportGenerator importGenerator = new ImportGenerator(context);
        for (TCTree imp : node.imports)
            importGenerator.scan(imp, generator);

        file.entryPoint = generator.addInstructions(preloadInstructions).genBody().genReturn(null).complete();
        return null;
    }


    private void registerGlobalVariables(TCTree.TCRootTree node, List<GlobalVariable> globals){
        GlobalRegistry reg = new GlobalRegistry();

        for (Tree importTree : node.getImports())
            importTree.accept(reg, globals);

        for (DefinitionTree definitionTree : node.getDefinitions())
            definitionTree.accept(reg, globals);

        for (StatementTree statement : node.getStatements())
            statement.accept(reg, globals);
    }


    /** The flags of the use directives on the top level and in namespaces (see TCUseTree#flagAddress). */
    private void registerUseFlags(TCTree.TCRootTree node, List<GlobalVariable> globals) {
        if (node.useFlagCount == 0) return;
        if (globals.size() != node.useFlagBase)
            throw new IllegalStateException("the flags of the use directives do not follow the globals");
        for (int i = 0; i < node.useFlagCount; i++)
            globals.add(new GlobalVariable("use#" + i, true, Visibility.PRIVATE));
    }

    @Override
    public Void visitFunction(TCTree.TCFunctionTree node, Void unused) {
        if (node.getName().equals("__main__")){
            // handle main function at the end when all
            // global loadings are detected and generated
            mainFunction = node;
            return null;
        }

        // creating a function runs none of its code: it may run before the imports
        if (node.getModifiers().getFlags().contains(Modifier.NATIVE)){
            earlyInstructions.add(new LoadNative(GenUtils.registerNative(context, node)));
        }
        else {
            FunctionGenerator generator = new FunctionGenerator(context, node);
            int index = generator.genParams().genBody().genReturn(null).complete();
            earlyInstructions.add(new LoadVirtual(index));
        }
        earlyInstructions.add(new StoreGlobal(node.sym.address));
        return null;
    }

    @Override
    public Void visitClass(TCTree.TCClassTree node, Void unused) {
        ClassGenerator generator = new ClassGenerator(context, node);
        int index = generator.generate();
        List<Instruction> target = preloadInstructions;
        if (!(node instanceof NamespaceClass) && definableBeforeImports(node)) {
            earlyClasses.add(node.sym);
            target = earlyInstructions;
        }
        target.addAll(GenUtils.genTypeLoading(context, node, index));
        target.add(new StoreGlobal(node.sym.address));
        return null;
    }

    /**
     * Whether the class can be defined before the imports run: its super class is not imported
     * (and is defined before the imports, if it is a class of this module), and the code that runs
     * when it is defined (the initializers of its static members and its nested classes) needs no
     * import: it calls no function or constructor of the module, which might use one.
     */
    private boolean definableBeforeImports(TCTree.TCClassTree node) {
        Set<Symbol> nested = new HashSet<>();
        if (!definableBeforeImports(node, nested)) return false;
        earlyClasses.addAll(nested);
        return true;
    }

    private boolean definableBeforeImports(TCTree.TCClassTree node, Set<Symbol> nestedClasses) {
        if (node.sym == null) return false;
        Symbol superClass = node.sym.superClass;
        if (superClass != null && !earlyClasses.contains(superClass)) return false;
        if (superClass == null && node.superName != null && !node.superName.isEmpty()) return false;

        for (TCTree member : node.members) {
            if (member instanceof TCTree.TCFunctionTree || member instanceof TCTree.TCConstructorTree) {
                continue;   // runs when it is called
            }
            if (member instanceof TCTree.TCVarDefsTree vars) {
                if (!vars.modifiers.flags.contains(Modifier.STATIC)) continue;   // runs in the constructor
                for (TCTree.TCVarDefTree var : vars.definitions)
                    if (var.initializer != null && !needsNoImport(var.initializer)) return false;
                continue;
            }
            if (member instanceof TCTree.TCClassTree nested && !(nested instanceof NamespaceClass)) {
                if (!definableBeforeImports(nested, nestedClasses)) return false;
                nestedClasses.add(nested.sym);
                continue;
            }
            return false;   // anything else (e.g. a namespace): define it after the imports
        }
        return true;
    }

    /**
     * Whether the code needs no import: it uses only builtins and variables (the variables of the
     * module are assigned after the imports either way), no imported name and no function or
     * class of the module, whose code might use an import.
     */
    private static boolean needsNoImport(TCTree code) {
        boolean[] early = {true};
        new TCTreeScanner<Void, Void>() {
            @Override
            public Void visitVariable(TCTree.TCVariableTree node, Void unused) {
                Symbol sym = node.sym;
                if (sym == null || (sym.kind != Symbol.Kind.VARIABLE && sym.kind != Symbol.Kind.BUILTIN))
                    early[0] = false;
                return super.visitVariable(node, unused);
            }
        }.scan(code, null);
        return early[0];
    }

    @Override
    public Void visitNamespace(TCTree.TCNamespaceTree node, Void unused) {
        return visitClass(new NamespaceClass(node), null);
    }

}
