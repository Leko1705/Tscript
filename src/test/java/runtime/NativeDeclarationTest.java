package runtime;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.ToolFactory;
import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;
import com.tscript.runtime.core.Builtins;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Native functions get their parameters from Tscript declarations: from the module
 * declaring them ({@code native function greet(name = "world");}) or, for builtins and
 * the methods of builtin types, from the prelude.
 */
public class NativeDeclarationTest {

    /** A native function declared in the test program. */
    public static class Greet extends NativeFunction {

        @Override
        public String getName() {
            return "greet";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            String name = TNIUtils.toString(env, arguments.get(0));
            String punctuation = TNIUtils.toString(env, arguments.get(1));
            if (name == null || punctuation == null) return null;
            env.getCurrentThread().getVM().getOut().println("hello " + name + punctuation);
            return Null.INSTANCE;
        }
    }

    /** A native method returning the object it belongs to. */
    public static class Me extends NativeFunction {

        @Override
        public String getName() {
            return "me";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return getOwner();
        }
    }

    private static final String PROGRAM = """
            module main;

            native function greet(name = "world", punctuation = "!");

            class A {
            public:
                native function me();
            }

            greet();
            greet("Tscript");
            greet(punctuation = "?");
            greet(punctuation = ".", name = "you");

            # every object gets its own copy of a native method
            var a = A();
            var b = A();
            print(same(a.me(), a));
            print(same(b.me(), b));

            try greet("a", "b", "c"); catch var e do print(e);
            try greet(nme = "x"); catch var e do print(e);

            # builtins and methods of builtin types: parameters from the prelude
            print("abcb".find("b", 2));
            print("abcb".find("b", backward = true, start = 3));
            print("abcb".find(start = 3, searchterm = "a"));
            print(String());
            print(String.join(["a", "b"], separator = "-"));
            print(Array(2, value = 7));
            print(Array.concat([1], [2]));
            print(Function(print) != null);
            print(Type.isOfType(1, Integer));
            try print(1, 2); catch var e do print(e);

            # natives of the tdk, registered by its .tsrt files; the methods of the
            # native thread object are declared in the prelude (internal.Thread)
            native function Thread_spawn_native(func, daemon);
            native function isJavaType(type);
            var thread = Thread_spawn_native(function() {}, false);
            thread.start();
            print(Type(thread.id()));
            print(isJavaType(1));
            """;

    private static final String EXPECTED = """
            hello world!
            hello Tscript!
            hello world?
            hello you.
            true
            true
            too many arguments for function 'greet'
            greet has not parameter 'nme'
            true
            true
            false

            a-b
            [7, 7]
            [1, 2]
            true
            true
            too many arguments for function 'print'
            Type<Real>
            false
            exit code: 0
            """;

    @Test
    public void nativesUseTheirTscriptDeclarations() throws IOException {
        String output = runProject(PROGRAM).replace("\r\n", "\n");
        Assertions.assertEquals(EXPECTED, output);
    }

    @Test
    public void everyBuiltinIsDeclaredInThePrelude() {
        for (String name : Prelude.builtinNames()) {
            TObject builtin = Builtins.load(Builtins.indexOf(name));
            Assertions.assertNotNull(builtin, name);
            if (builtin instanceof Callable callable)
                Assertions.assertNotNull(callable.getParameters(null), name);
        }
        Assertions.assertEquals(Builtins.indexOf("print"), Prelude.builtinNames().indexOf("print"));
    }

    @Test
    public void everyMethodOfABuiltinTypeIsDeclaredInThePrelude() {
        Map<String, List<TObject>> samples = Map.of(
                "Type", List.of(Type.TYPE),
                "String", List.of(TString.TYPE, new TString("")),
                "Real", List.of(TReal.TYPE, new TReal(1.0)),
                "Range", List.of(Range.TYPE, new Range(new TInteger(0), new TInteger(1))),
                "Array", List.of(TArray.TYPE, new TArray()),
                "Dictionary", List.of(TDictionary.TYPE, new TDictionary()));

        Set<String> implemented = new HashSet<>();
        for (Map.Entry<String, List<TObject>> entry : samples.entrySet()) {
            for (TObject sample : entry.getValue()) {
                for (Member member : sample.getMembers()) {
                    if (!(member.get() instanceof NativeFunction function)) continue;
                    String qualifiedName = entry.getKey() + "." + member.getName();
                    Assertions.assertTrue(Prelude.declares(qualifiedName), qualifiedName + " is not declared in the prelude");
                    // resolves the declaration
                    Assertions.assertEquals(Prelude.parameters(qualifiedName), function.getParameters(null));
                    implemented.add(qualifiedName);
                }
            }
        }

        for (String declared : Prelude.declaredNatives()) {
            String type = declared.contains(".") ? declared.substring(0, declared.indexOf('.')) : null;
            if (type == null || !samples.containsKey(type)) continue;
            Assertions.assertTrue(implemented.contains(declared), declared + " is declared but not implemented");
        }
    }

    @Test
    public void nativeFunctionsMustDeclareTheirParameters() {
        CompileException e = Assertions.assertThrows(CompileException.class, () -> compile("native function f;"));
        Assertions.assertEquals("missing '('", e.message);
        Assertions.assertDoesNotThrow(() -> compile("native function f(a, b = 1);"));
    }

    @Test
    public void nativeClassesAreOnlyAllowedInThePrelude() {
        CompileException e = Assertions.assertThrows(CompileException.class,
                () -> compile("native class A { public: native constructor(x); }"));
        Assertions.assertEquals("native classes can only be declared in the Tscript prelude", e.message);
        e = Assertions.assertThrows(CompileException.class,
                () -> compile("class A { public: native constructor(x); }"));
        Assertions.assertEquals("native constructors can only be declared in the Tscript prelude", e.message);
    }

    private static void compile(String program) {
        ToolFactory.createDefaultTscriptCompiler().run(
                new ByteArrayInputStream(program.getBytes(StandardCharsets.UTF_8)), new ByteArrayOutputStream(), null);
    }

    private static String runProject(String program) throws IOException {
        Path root = Files.createTempDirectory("tscript-native-test");
        Path src = Files.createDirectories(root.resolve("src"));
        Files.writeString(src.resolve("main.tscript"), program);
        String tdk = new File("exampleProject/tdk").getAbsolutePath();
        Files.writeString(root.resolve("project.tsrt"), String.join("\n",
                "src " + src,
                "out " + root.resolve("out"),
                "run main",
                "package " + tdk,
                "native " + Greet.class.getName(),
                "native " + Me.class.getName(),
                "jit off",
                ""));

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        PrintStream oldOut = System.out, oldErr = System.err;
        try {
            System.setOut(stream);
            System.setErr(stream);
            int exitCode = ProjectFileRunner.runTscriptProject(ProjectFile.parse(root.resolve("project.tsrt").toString()));
            stream.println("exit code: " + exitCode);
        }
        finally {
            System.setOut(oldOut);
            System.setErr(oldErr);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
