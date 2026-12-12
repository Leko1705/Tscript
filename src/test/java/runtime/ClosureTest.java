package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * The captured values of a lambda ({@code function[c]() {...}}) are members of the lambda: they
 * can be assigned, the assigned values persist between calls, and the captured variable outside
 * is not changed.
 */
public class ClosureTest {

    private static void assertPrints(String expected, String program, String... toml) throws IOException {
        Assertions.assertEquals(expected + "exit code: 0\n", TestProjects.run(Map.of("main.tscript", program), toml));
    }

    @Test
    public void capturedValuesCanBeAssignedAndPersist() throws IOException {
        assertPrints("""
                1
                2
                0
                10
                20
                3
                """, """
                var c = 0;
                var inc = function[c]() { c += 1; return c; };
                print(inc()); print(inc()); print(c);
                var add = function[c]() { c = c + 10; return c; };
                print(add()); print(add()); print(inc());
                """);
    }

    @Test
    public void everyLambdaHasItsOwnCapturedValues() throws IOException {
        assertPrints("""
                [[0,1],[0,2],[2,21]]
                [2,3,2]
                [14,9]
                [23,9]
                2
                """, """
                var fs = [];
                for var i in 0:3 do fs.push(function[i, j = i * 10]() { j += 1; return [i, j]; });
                print([fs[0](), fs[0](), fs[2]()]);
                var x = 1;
                var outer = function[x]() { return function[x]() { x += 1; return x; }; };
                var a = outer(); var b = outer();
                print([a(), a(), b()]);
                var c = 5;
                var f = function[c](p) { p = 9; c = p + c; return [c, p]; };
                print(f(1)); print(f(1));
                class O { public: var cb; }
                var o = O(); var n = 0;
                o.cb = function[n]() { n += 1; return n; };
                o.cb();
                print(o.cb());
                """);
    }

    @Test
    public void capturedValuesInHotLoops() throws IOException {
        String program = """
                var step = 3;
                var sum = function[step, total = 0](n) {
                    for var i in 0:n do total += i % step;
                    return total;
                };
                print(sum(100000)); print(sum(10));
                var counter = function[count = 0]() { count += 1; return count; };
                var last = 0;
                for var i in 0:100000 do last = counter();
                print(last);
                """;
        String expected = "99999\n100008\n100000\n";
        assertPrints(expected, program);
        assertPrints(expected, program, "jit = true");
    }
}
