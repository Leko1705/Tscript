package runtime;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.ToolFactory;
import com.tscript.runtime.tni.*;
import com.tscript.runtime.typing.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Native classes declared in programs: implemented by a {@link NativeClass}, with native and
 * non-native members, and super classes of non-native classes.
 */
public class NativeClassTest {

    /** The Java implementation of {@code native class Counter}. */
    public static class CounterClass extends NativeClass {

        @Override
        public String getName() {
            return "Counter";
        }

        @Override
        public NativeObject construct(Environment env, List<TObject> arguments) {
            if (!(arguments.get(0) instanceof TInteger start)) {
                env.reportRuntimeError("Integer expected");
                return null;
            }
            return new Counter(start.getValue());
        }
    }

    /** {@code native class Clamped}: the same implementation under another name. */
    public static class ClampedClass extends CounterClass {
        @Override
        public String getName() {
            return "Clamped";
        }
    }

    public static class Counter implements NativeObject {
        private final Members members = new Members();

        Counter(int start) {
            members.defineField("count", new TInteger(start));
            members.defineMethod(new NativeFunction() {
                @Override
                public String getName() {
                    return "increment";
                }

                @Override
                public TObject evaluate(Environment env, List<TObject> arguments) {
                    Counter self = (Counter) getOwner();
                    int by = ((TInteger) arguments.get(0)).getValue();
                    int count = ((TInteger) self.members.getField("count")).getValue();
                    self.members.setField("count", new TInteger(count + by));
                    return Null.INSTANCE;
                }
            });
        }

        @Override
        public Members nativeMembers() {
            return members;
        }
    }

    private static final String PROGRAM = """
            module main;

            native class Counter {
            public:
                native constructor(start = 0);
                native var count;
                native function increment(by = 1);

                var history = [];

                function twice() {
                    increment();
                    increment();
                    history.push(count);
                    return this;
                }

                function __str__() {
                    return "Counter(" + count + ")";
                }

            private:
                function secret() { return 42; }

            public:
                function revealed() { return secret(); }
            }

            var c = Counter();
            c.increment(5);
            print(c.count);
            c.twice().twice();
            print(c);
            print(c.history);
            print(c.revealed());
            print(Type(c));
            print(Type(c) == Counter);
            print(Counter(10).count);
            try c.secret(); catch var e do print(e);

            # a non-native constructor calls the native constructor with super(...)
            native class Clamped {
            public:
                constructor(x) : super(math.max(0, x)) {
                    print("constructed with " + count);
                }
                native var count;
                native function increment(by = 1);
            }

            # a non-native class extending a native class
            class Named : Counter {
            public:
                var name;
                constructor(name, start) : super(start) {
                    this.name = name;
                }
                function describe() {
                    return name + "=" + count;
                }
            }

            var n = Named("n", 3);
            n.increment();
            n.twice();
            print(n.describe());
            print(n);
            print(Type.superclass(Named) == Counter);
            print(Type.isOfType(n, Counter));
            var cl = Clamped(-5);
            cl.increment();
            print(cl.count);
            """;

    private static final String EXPECTED = """
            5
            Counter(9)
            [7,9]
            42
            <Type Counter>
            true
            10
            secret has private access
            n=6
            Counter(6)
            true
            true
            constructed with 0
            1
            exit code: 0
            """;

    @Test
    public void nativeClassesOfPrograms() throws IOException {
        String output = TestProjects.run(withNatives(TestProjects.create(Map.of("main.tscript", PROGRAM)),
                new CounterClass(), new ClampedClass()));
        Assertions.assertEquals(EXPECTED, output);
    }

    private static final String HOT_PROGRAM = """
            module main;

            native class Counter {
            public:
                native constructor(start = 0);
                native var count;
                native function increment(by = 1);
                var calls = 0;
                function step(i) {
                    calls += 1;
                    increment(i % 3);
                    return count;
                }
            }

            class Named : Counter {
            public:
                var name;
                constructor(name) : super(1) { this.name = name; }
                function both(i) { return step(i) + count; }
            }

            var sum = 0;
            for var i in 0:3000 do {
                var c = Counter(i);
                sum += c.step(i);
                var n = Named("x");
                sum += n.both(i);
                var f = function[c](x) { return c.step(x); };
                sum += f(i);
            }
            print(sum);
            """;

    /** The JIT gives up on native classes (EXTEND, constructors of native classes) but stays correct. */
    @Test
    public void nativeClassesWithTheJit() throws IOException {
        String interpreted = TestProjects.run(withNatives(TestProjects.create(Map.of("main.tscript", HOT_PROGRAM)),
                new CounterClass()));
        System.setProperty("tscript.jit.threshold", "2");
        System.setProperty("tscript.jit.threshold2", "5");
        System.setProperty("tscript.jit.threshold3", "10");
        try {
            String compiled = TestProjects.run(withNatives(TestProjects.create(Map.of("main.tscript", HOT_PROGRAM), "jit = true"),
                    new CounterClass()));
            Assertions.assertEquals(interpreted, compiled);
            Assertions.assertTrue(interpreted.endsWith("exit code: 0\n"), interpreted);
        }
        finally {
            System.clearProperty("tscript.jit.threshold");
            System.clearProperty("tscript.jit.threshold2");
            System.clearProperty("tscript.jit.threshold3");
        }
    }

    @Test
    public void nativeMembersAreOnlyAllowedInNativeClasses() {
        Assertions.assertEquals("native fields are only allowed in native classes",
                compileError("class A { public: native var x; }"));
        Assertions.assertEquals("native constructors are only allowed in native classes",
                compileError("class A { public: native constructor(x); }"));
        Assertions.assertEquals("native classes can not extend other classes",
                compileError("class B {} native class A : B {}"));
        Assertions.assertEquals("native fields can not be initialized",
                compileError("native class A { public: native var x = 1; }"));
        Assertions.assertEquals("the constructor of a native class must call the native constructor with ': super(...)'",
                compileError("native class A { public: constructor(x) {} }"));
        // native methods are allowed in every class
        Assertions.assertNull(compileError("class A { public: native function f(); }"));
        Assertions.assertNull(compileError("native class A { public: native var x; function f() { return x; } }"));
    }

    private static String compileError(String program) {
        try {
            ToolFactory.createDefaultTscriptCompiler().run(
                    new ByteArrayInputStream(program.getBytes(StandardCharsets.UTF_8)), new ByteArrayOutputStream(), null);
            return null;
        }
        catch (CompileException e) {
            return e.message;
        }
    }

    /** Registers the native classes for the module main, as a jar of natives does. */
    private static com.tscript.projectfile.ProjectFile withNatives(com.tscript.projectfile.ProjectFile project, NativeClass... classes) {
        project.addNatives(new com.tscript.runtime.tni.NativeModule() {
            public String module() { return "main"; }
            public void register(com.tscript.runtime.tni.NativeRegistry registry) {
                for (NativeClass nativeClass : classes) registry.nativeClass(nativeClass);
            }
        });
        return project;
    }
}
