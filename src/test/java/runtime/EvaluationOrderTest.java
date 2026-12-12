package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Operands are evaluated from left to right, as in the reference implementation (the web version);
 * an assignment evaluates its value before its target.
 */
public class EvaluationOrderTest {

    private static void assertPrints(String expected, String program, String... toml) throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", program), toml);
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
    public void theValueIsEvaluatedBeforeTheContainerAndTheKey() throws IOException {
        // reading: the container before the key; assigning: the value first (as in the reference)
        assertPrints("""
                a
                1
                20
                7
                a
                0
                [7,20]
                9
                m
                1
                0
                [[1,2],[9,4]]
                1
                5
                0
                Integer is not writeable
                """, """

                var a = [10, 20];
                var m = [[1, 2], [3, 4]];
                function f(x) { if x == a then print("a"); else if x == m then print("m"); else print(x); return x; }
                print(f(a)[f(1)]);
                f(a)[f(0)] = f(7);
                print(a);
                f(m)[f(1)][f(0)] = f(9);
                print(m);
                try f(5)[f(0)] = f(1); catch var e do print(e);
                """);
    }

    @Test
    public void theOrderHoldsInCompiledLoops() throws IOException {
        assertPrints("[1,2,1,2]\n[k,v,k,v]\n[3,4,3,4]\n-1434336484\n[704882705,[99998,99999]]\n", """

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
                var slots = [0, 0];
                var sum = 0;
                for var i in 0:100000 do { slots[i % 2] = i; sum += slots[(i + 1) % 2]; }
                print([sum, slots]);
                """);
    }

    @Test
    public void theTargetOfACompoundAssignmentIsEvaluatedOnce() throws IOException {
        assertPrints("""
                5
                1
                [10,25]
                1
                obj
                2
                obj
                0
                [11,25]
                obj
                2
                3
                m
                1
                0
                [[1,2],[6,4]]
                b
                obj
                k
                {k:ab}
                5
                0
                [8,8]
                """, """

                var a = [10, 20];
                function f(x) { print(x); return x; }
                a[f(1)] += f(5);
                print(a);
                class O { public: var field = 1; var items = [10, 25]; }
                var o = O();
                function g(x) { print("obj"); return x; }
                g(o).field += f(1);
                print(o.field);
                g(o).items[f(0)] += 1;
                print(o.items);
                g(o).field *= 3;
                print(o.field // 3);
                var m = [[1, 2], [3, 4]];
                function h(x) { if x == m then print("m"); else print(x); return x; }
                h(m)[h(1)][h(0)] += f(3);
                print(m);
                o.items = {"k": "a"};
                g(o).items[f("k")] += f("b");
                print(o.items);
                var n = [3, 8];
                for var i in 0:5 do n[0] += 1;
                print(n[0] - 3);
                n[f(0)] = n[1];
                print(n);
                """);
    }

    @Test
    public void compoundAssignmentsToVariablesAndMembers() throws IOException {
        assertPrints("""
                2
                8
                2
                4
                3
                24
                3
                8
                ab
                """, """

                var x = 3;
                x -= 1; print(x);
                x ^= 3; print(x);
                x //= 3; x %= 3; print(x);
                x <<= 1; print(x);
                x >>>= 1; x += 1; x >>= 0; print(x);
                class P { public: var v = 1; }
                class C : P { public: static var s = 2;
                    function run() { v += 1; this.v += 10; super.v *= 2; return v; }
                    function stat() { s += 1; return s; } }
                var c = C();
                print(c.run());
                print(c.stat());
                C.s += 5; print(C.s);
                var str = "a"; str += "b"; print(str);
                """);
    }

    @Test
    public void compoundAssignmentErrorsReportTheTarget() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                var a = [1];
                a[0] += true;
                """));
        Assertions.assertTrue(output.contains("can not add Integer and Boolean"), output);
        Assertions.assertTrue(output.contains("line: 2"), output);
        output = TestProjects.run(Map.of("main.tscript", """
                var a = [1];

                a[5] += 1;
                """));
        Assertions.assertTrue(output.contains("line: 3"), output);
        Assertions.assertFalse(output.endsWith("exit code: 0\n"), output);
    }

    @Test
    public void compoundAssignmentsInHotLoops() throws IOException {
        String program = """

                var calls = 0;
                function f(x) { calls += 1; return x; }
                class Box { public: var value = 0; var slots = [0, 0, 0]; }
                var box = Box();
                var counts = [0, 0, 0];
                var d = {"a": 0};
                for var i in 0:200000 do {
                    counts[f(i % 3)] += f(1);
                    f(box).value += i % 7;
                    f(box).slots[i % 3] -= 2;
                    d["a"] += 1;
                    var local = i; local *= 2; local //= 2;
                    if local != i then print("wrong");
                }
                print(counts);
                print([box.value, box.slots, d["a"], calls]);
                """;
        String expected = "[66667,66667,66666]\n[599994,[-133334,-133334,-133332],200000,800000]\n";
        assertPrints(expected, program);
        assertPrints(expected, program, "jit = true");
    }

    @Test
    public void theCalledExpressionIsEvaluatedBeforeTheArguments() throws IOException {
        // as in the reference implementation
        String program = """
                var log = [];
                function t(x) { log.push(x); return x; }
                function h(a, b) { log.push("h"); return a; }
                function getH() { log.push("getH"); return h; }
                class C { public: var arr; constructor() { arr = [h]; }
                    function m(a, b) { log.push("m"); return a; } }
                function obj() { log.push("obj"); return C(); }
                h(t(1), t(2)); print(log); log = [];
                getH()(t(1), t(2)); print(log); log = [];
                obj().m(t(1), t(2)); print(log); log = [];
                obj().arr[t(0)](t(1), b = t(2)); print(log); log = [];
                var total = 0;
                for var i in 0:20000 do total += obj().m(t(i), t(1));
                print([total, log.size()]);
                """;
        String expected = """
                [1,2,h]
                [getH,1,2,h]
                [obj,1,2,m]
                [obj,0,1,2,h]
                [199990000,80000]
                """;
        assertPrints(expected, program);
        assertPrints(expected, program, "jit = true");
    }
}
