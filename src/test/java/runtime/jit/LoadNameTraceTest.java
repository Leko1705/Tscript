package runtime.jit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Loops that use names looked up at runtime (LOAD_NAME: the inherited members of a super class
 * imported from another module) are traced and compiled instead of aborting, and the compiled
 * code finds the same entities as the interpreter.
 */
public class LoadNameTraceTest {

    private static final String[] KEYS = {
            "tscript.jit.threshold", "tscript.jit.threshold2", "tscript.jit.threshold3", "tscript.jit.debug"};

    private static final String SHAPE = """
            class Shape {
            protected:
                var scale = 2;
                function area() { return 0; }
            public:
                var count = 0;
                constructor() { }
            }
            """;

    private static final String SQUARE = """
            from shape import Shape;
            class Square : Shape {
            private:
                var side;
            public:
                constructor(side) : super() { this.side = side; }
                # scale, count and area are inherited from a class of another module
                function total(n) {
                    var s = 0;
                    for var i in 0:n do { count += 1; s += scale * side + area() + Integer(1.5); }
                    return s + count;
                }
            }
            print(Square(3).total(20000));
            print(Square(4).total(5));
            var sq = Square(5);
            var t = 0;
            for var i in 0:3000 do t += sq.total(3);
            print(t);
            """;

    @Test
    public void inheritedMembersOfAnImportedClassAreCompiled() throws Exception {
        Map<String, String> sources = Map.of("shape.tscript", SHAPE, "main.tscript", SQUARE);
        String output = run(sources, true, true);
        Assertions.assertFalse(output.contains("unsupported instruction LOAD_NAME"),
                "a trace was aborted at LOAD_NAME:\n" + output);
        Assertions.assertTrue(output.contains("[jit] compiled loop Square.total"), "the loop was not compiled:\n" + output);
        // the members are read at fixed indices, the builtin is loaded directly
        Assertions.assertFalse(output.contains("LoadName["), "a name is looked up at runtime:\n" + output);
        Assertions.assertEquals(run(sources, false, false), run(sources, true, false));
    }

    private static String run(Map<String, String> sources, boolean jit, boolean debug) throws Exception {
        if (jit) for (int i = 0; i < 3; i++) System.setProperty(KEYS[i], "2");
        if (debug) System.setProperty("tscript.jit.debug", "true");
        try {
            return runtime.TestProjectsAccess.run(sources, "jit = " + jit);
        }
        finally {
            for (String key : KEYS) System.clearProperty(key);
        }
    }
}
