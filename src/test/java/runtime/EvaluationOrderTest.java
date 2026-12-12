package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/** Operands are evaluated from left to right, like in JavaScript (and so the web version). */
public class EvaluationOrderTest {

    private static void assertPrints(String expected, String program) throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", program));
        Assertions.assertEquals(expected + "exit code: 0\n", output);
    }

    @Test
    public void argumentsAndLiteralsAreEvaluatedFromLeftToRight() throws IOException {
        assertPrints("""
                1
                2
                3
                [1,2,3]
                k1
                v1
                k2
                v2
                {k1:again,k2:v2}
                arg1
                arg2
                [arg1,arg2,3]
                named b
                named a
                [named a,named b,3]
                l
                r
                lr
                s1
                s2
                [s1,s2]
                """, """

                function f(x) { print(x); return x; }
                print([f(1), f(2), f(3)]);
                print({f("k1"): f("v1"), f("k2"): f("v2"), "k1": "again"});
                function g(a, b, c=3) { return [a, b, c]; }
                print(g(f("arg1"), f("arg2")));
                print(g(b=f("named b"), a=f("named a")));
                print(f("l") + f("r"));
                class P { public: var x; var y; constructor(a, b) { x = a; y = b; } }
                class Q : P { public: constructor(a, b) : super(f(a), f(b)) {} }
                var q = Q("s1", "s2");
                print([q.x, q.y]);
                """);
    }

    @Test
    public void theOrderHoldsInCompiledLoops() throws IOException {
        assertPrints("[1,2,1,2]\n[k,v,k,v]\n[3,4,3,4]\n-1434336484\n", """

                var log = [];
                function f(x) { log.push(x); return x; }
                function pair(a, b) { return a; }
                class P { public: var x; constructor(a) { x = a; } }
                class Q : P { public: constructor(a, b) : super(a) {} }
                for var i in 0:50000 do { var a = [f(1), f(2)]; }
                print(log[0:4]);
                log = [];
                for var i in 0:50000 do { var d = {f("k"): f("v")}; }
                print(log[0:4]);
                log = [];
                for var i in 0:50000 do { var q = Q(f(3), f(4)); pair(q, 0); }
                print(log[0:4]);
                function sub3(a, b, c) { return a * 100 + b * 10 - c; }
                var total = 0;
                for var i in 0:200000 do total += sub3(i % 5, i % 3, i % 7) + i - 4;
                print(total);
                """);
    }
}
