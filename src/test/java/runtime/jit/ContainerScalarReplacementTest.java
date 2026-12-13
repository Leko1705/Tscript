package runtime.jit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Arrays and dictionaries that are allocated and changed in a trace (push, pop, writes at
 * constant indices or keys, ...) without escaping are removed, also if compiled code is left with
 * the container in a frame state (it is created there).
 */
public class ContainerScalarReplacementTest {

    private static final String[] KEYS = {
            "tscript.jit.threshold", "tscript.jit.threshold2", "tscript.jit.threshold3", "tscript.jit.debug"};

    private static final String PROGRAM = """
            function f(a = []) { a.push(1); return a.size(); }
            var total = 0;
            for var i in 0:5000 do total += f();
            print(total);

            function g(x, d = {"n": 0}) { d["n"] = d["n"] + x; d["m"] = 1; return d["n"] + d.size(); }
            total = 0;
            for var i in 0:5000 do total += g(i);
            print(total);

            function h(x) { var a = [x]; a.push(x * 2); var y = x + 1; return a.pop() + a[0] + y; }
            total = 0;
            for var i in 0:5000 do total += h(i);
            for var i in 0:10 do total += h(i + 0.5);
            print(total);
            """;

    @Test
    public void changedContainersAreRemoved() throws Exception {
        String output = run(true, true);
        Assertions.assertTrue(output.contains("[jit] removed allocation of Array"), "no array was removed:\n" + output);
        Assertions.assertTrue(output.contains("[jit] removed allocation of Dictionary"), "no dictionary was removed:\n" + output);
    }

    @Test
    public void resultsAreTheSameAsInTheInterpreter() throws Exception {
        Assertions.assertEquals(run(false, false), run(true, false));
    }

    private static String run(boolean jit, boolean debug) throws Exception {
        if (jit) for (int i = 0; i < 3; i++) System.setProperty(KEYS[i], "2");
        if (debug) System.setProperty("tscript.jit.debug", "true");
        try {
            return runtime.TestProjectsAccess.run(Map.of("main.tscript", PROGRAM), "jit = " + jit);
        }
        finally {
            for (String key : KEYS) System.clearProperty(key);
        }
    }
}
