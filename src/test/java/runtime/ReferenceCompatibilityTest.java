package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Programs whose behaviour must match the reference implementation of Tscript
 * (https://github.com/TGlas/tscript).
 */
public class ReferenceCompatibilityTest {

    private static String run(String code) throws IOException {
        return TestProjects.run(Map.of("main.tscript", code));
    }

    private static void assertOutput(String code, String expected) throws IOException {
        Assertions.assertEquals(expected + "\nexit code: 0\n", run(code), code);
    }

    @Test
    public void operatorPrecedences() throws IOException {
        assertOutput("print(-2^2);", "-4");
        assertOutput("print(2^-1);", "0.5");
        assertOutput("print(--5);", "5");
        assertOutput("print(not 1 == 2);", "true");
        assertOutput("print(not true and false);", "false");
        assertOutput("print(true or false and false);", "true");
        assertOutput("print(true xor true or true);", "true");
        assertOutput("var a = 1; print(a+1:5);", "2:5");
        assertOutput("print(2^3^2);", "64");
        assertOutput("print(1 < 2 == true);", "true");
        assertOutput("var x = 2; x = x * 3 + 1; print(x);", "7");
    }

    @Test
    public void lexer() throws IOException {
        assertOutput("var x1 = 3; function get2() { return x1; } print(get2());", "3");
        assertOutput("print(\"say \\\"hi\\\" \\u0041\\t\\/ \\\\\");", "say \"hi\" A\t/ \\");
        assertOutput("print(1e3); print(2.5E-1); print(0xff); print(1_000);", "1000\n0.25\n255\n1000");
        assertOutput("var in = 3; print(in);", "3");
        assertOutput("print(\"äöü\".size());", "3");
        Assertions.assertTrue(run("print(3000000000);").contains("integer literal too large"));
        Assertions.assertTrue(run("var export = 1;").contains("identifier expected"));
    }

    @Test
    public void arithmetic() throws IOException {
        assertOutput("print(7 // 2); print(-7 // 2); print(7 // -2);", "3\n-4\n-3");
        assertOutput("print(-7 % 3); print(7 % -3); print(-7.5 % 2); print(-7.5 // 2);", "2\n1\n0.5\n-4");
        assertOutput("print(2^31); print(5 / 2); print(4 / 2);", "-2147483648\n2.5\n2");
        assertOutput("print(2147483647 + 1);", "-2147483648");
        Assertions.assertTrue(run("print(5 // 0);").contains("division by zero"));
        Assertions.assertTrue(run("print(5 % 0);").contains("division by zero"));
    }

    @Test
    public void comparisons() throws IOException {
        assertOutput("print(1.0 == 1); print([1, 2.0] == [1.0, 2]); print({\"a\": [1]} == {\"a\": [1.0]});", "true\ntrue\ntrue");
        assertOutput("print(\"ab\" < \"b\"); print([1, 2] < [1, 3]); print([1, 2] < [1, 2, 0]); print(null <= null);",
                "true\ntrue\ntrue\ntrue");
        assertOutput("print(Real.nan() == Real.nan()); print(Real.nan() < 1); print(Real.nan() > 1);", "true\nfalse\nfalse");
    }

    @Test
    public void printing() throws IOException {
        assertOutput("print([1, \"x\", null, true, 1.5]); print({\"a\": 1, \"b\": [2]});", "[1,x,null,true,1.5]\n{a:1,b:[2]}");
        assertOutput("print(Real(1)); print(1e21); print(1e-7); print(0.1 + 0.2);", "1\n1e+21\n1e-7\n0.30000000000000004");
        assertOutput("function f() {} print(f); print(Integer); print(Type(1)); class A {} print(A());",
                "<Function f>\n<Type Integer>\n<Type Integer>\n<A>");
        assertOutput("class B { public: function __str__() { return \"bee\"; } } print([B()]);", "[bee]");
        Assertions.assertTrue(run("var a = []; a.push(a); print(a);").contains("recursive data structure"));
    }

    @Test
    public void builtins() throws IOException {
        assertOutput("print(Integer(-3.7)); print(Integer(\"12.9\")); print(Integer(true)); print(Real(\"-2.5e1\"));", "-4\n12\n1\n-25");
        assertOutput("print(\"hello\".find(\"l\")); print(\"hello\".find(\"z\")); print(\"hello\".find(\"l\", 4, true));", "2\nnull\n3");
        assertOutput("print(String.fromUnicode(65)); print(String.fromUnicode([72, 105]));", "A\nHi");
        assertOutput("print((0:3).size()); print((5:2).size());", "3\n0");
        assertOutput("print([1, 2, 3, 4, 5].slice(1, 3)); print([1, 2, 3, 4, 5].slice(-2, 10));", "[2,3]\n[4,5]");
        assertOutput("print(Dictionary.merge({\"a\": 1, \"b\": 2}, {\"b\": 3}));", "{a:1,b:3}");
        assertOutput("var a = [1, 2]; var b = Array(a); b.push(3); print(a);", "[1,2]");
        assertOutput("print(1); terminate(); print(2);", "1");
        Assertions.assertTrue(run("assert(false);").contains("assertion failed"));
        assertOutput("print(version()[\"major\"] >= 1);", "true");
        StringBuilder big = new StringBuilder("var a = [");
        for (int i = 0; i < 300; i++) big.append(i == 0 ? "" : ",").append(i);
        assertOutput(big.append("]; print(a.size()); print(a[299]);").toString(), "300\n299");
    }

    @Test
    public void math() throws IOException {
        assertOutput("print(math.sqrt(16)); print(math.abs(-3)); print(math.sign(-2.5)); print(math.round(2.5)); print(math.floor(-1.5));",
                "4\n3\n-1\n3\n-2");
        assertOutput("print(math.max(\"a\", \"b\")); print(math.min(3, 2.5)); print(Type(math.abs(-3)));", "b\n2.5\n<Type Integer>");
        assertOutput("use namespace math; print(cos(0)); print(atan2(0, 1)); print(pow(2, 10));", "1\n0\n1024");
        assertOutput("var r = math.random(); print(r >= 0 and r < 1);", "true");
    }

    @Test
    public void forLoopWithExistingVariable() throws IOException {
        assertOutput("var i = 0; for i in 0:3 do print(i); print(\"i=\" + i);", "0\n1\n2\ni=2");
        assertOutput("for var k in [5, 6] do print(k);", "5\n6");
        assertOutput("var n = 0; for 0:4 do n += 1; print(n);", "4");
        Assertions.assertTrue(run("for j in 0:3 do print(j);").contains("can not find symbol 'j'"));
    }

    @Test
    public void useDirectives() throws IOException {
        assertOutput("""
                namespace N { function g() { return 7; } function k() { return 8; } namespace M { function z() { return 9; } } }
                use N.g, N.k as kk;
                print(g()); print(kk());
                from N use M.z as zz, k;
                print(zz()); print(k());
                function f() { use namespace N.M; return z(); }
                print(f());
                use N.g;
                """, "7\n8\n9\n8\n9");
    }

    @Test
    public void include() throws IOException {
        var project = TestProjects.create(Map.of("main.tscript", """
                include "../lib/util.tscript";
                include "../lib/deep.tscript";
                print(twice(3));
                """));
        Path lib = Files.createDirectories(Path.of(project.getSourcePaths().iterator().next()).resolveSibling("lib"));
        Files.writeString(lib.resolve("util.tscript"), "include \"deep.tscript\";\nfunction twice(x) { return deep(x) * 2; }\n");
        Files.writeString(lib.resolve("deep.tscript"), "function deep(x) { return x + 1; }\n");
        Assertions.assertEquals("8\nexit code: 0\n", TestProjects.run(project));
    }

    @Test
    public void accessToLocalsOfEnclosingFunctionsIsACompileError() throws IOException {
        String output = run("function outer() { var x = 1; function inner() { return x; } return inner(); } print(outer());");
        Assertions.assertTrue(output.startsWith("compile error: can not access 'x'"), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void compileErrorsHaveNoJavaStackTrace() throws IOException {
        String output = run("print(;");
        Assertions.assertTrue(output.startsWith("compile error: "), output);
        Assertions.assertTrue(output.contains("main.tscript (line: 1)"), output);
        Assertions.assertFalse(output.contains("Exception"), output);
    }

    @Test
    public void containers() throws IOException {
        assertOutput("var a = 5:15; print(a[2]); print(a[2:6]); print(a.size()); print(Type(a.size()));", "7\n7:11\n10\n<Type Real>");
        assertOutput("print(\"abcde\"[2:7]); print(\"abcde\"[-7:7]); print(\"abcde\"[2:-7]);", "cde\nabcde\n");
        assertOutput("print([1, 2, 3][1:10]); print([1, 2, 3][2:1]);", "[2,3]\n[]");
        assertOutput("print(Array(5:8)); print(String.join([1, \"a\", true], \"/\"));", "[5,6,7]\n1/a/true");
        assertOutput("print(Real.nan().isFinite()); print(Real.inf().isFinite());", "false\nfalse");
        Assertions.assertTrue(run("[].pop();").contains("empty Array"));
        Assertions.assertTrue(run("var x = Array(-2, null);").contains("must not be negative"));
    }

    @Test
    public void constantDefaultValues() throws IOException {
        assertOutput("function f(a = 3 + 3, b = 2 ^ 8, c = -1, d = \"a\" + 1, e = not true) { print([a, b, c, d, e]); } f();",
                "[6,256,-1,a1,false]");
        Assertions.assertTrue(run("function f(a = math.sqrt(2)) {}").contains("default values must be constant"));
    }

    @Test
    public void assignmentTargets() throws IOException {
        Assertions.assertTrue(run("42 = 0;").contains("can not assign to this expression"));
        Assertions.assertTrue(run("Integer = 0;").contains("can not assign to the builtin 'Integer'"));
    }

    @Test
    public void functionsInBlocksCanNotAccessLocalsOfTheBlock() throws IOException {
        Assertions.assertTrue(run("for var a in [1] do { function foo() { print(a); } foo(); }")
                .startsWith("compile error: can not access 'a'"));
    }

    @Test
    public void checkstyle() throws IOException {
        String good = "if true then {\n    print(1);\n}\nclass Foo {\npublic:\n    var x;\n}\n";
        Assertions.assertEquals("1\nexit code: 0\n", TestProjects.run(Map.of("main.tscript", good), "[build]", "checkstyle = true"));
        Assertions.assertTrue(TestProjects.run(Map.of("main.tscript", "if true then {\nprint(1);\n}\n"), "[build]", "checkstyle = true")
                .contains("invalid line indentation"));
        Assertions.assertTrue(TestProjects.run(Map.of("main.tscript", "if true then {\n    print(1);\n    }\n"), "[build]", "checkstyle = true")
                .contains("inconsistent block indentation"));
        Assertions.assertTrue(TestProjects.run(Map.of("main.tscript", "var Foo = 1;\n"), "[build]", "checkstyle = true")
                .contains("'Foo' should start with a lower case letter"));
        Assertions.assertTrue(TestProjects.run(Map.of("main.tscript", "class bar {}\n"), "[build]", "checkstyle = true")
                .contains("'bar' should start with a capital letter"));
        // without checkstyle the style is not checked
        Assertions.assertEquals("1\nexit code: 0\n", TestProjects.run(Map.of("main.tscript", "if true then {\nprint(1);\n}\n")));
    }

    @Test
    public void comments() throws IOException {
        assertOutput("#\nprint(1);\n#* a **#\nprint(2);\n#*\nmulti\n*# print(3);", "1\n2\n3");
        Assertions.assertTrue(run("#\n#\n\nprint(x);").contains("(line: 4)"));
    }

    @Test
    public void trailingCommas() throws IOException {
        assertOutput("print([1, 2, ]); print({\"a\": 1, });", "[1,2]\n{a:1}");
    }

    @Test
    public void useOnTheTopLevelAppliesToFunctions() throws IOException {
        assertOutput("""
                function f(x) { return cos(x) + max(1, 2); }
                use namespace math;
                for var i in 0:2 do print(f(0) + i);
                class Face { public: var c; constructor(c) { this.c = c; } }
                print(Face(3).c);
                """, "3\n4\n3");
    }

    @Test
    public void sortingUsesTheOrderOfTheLessOperator() throws IOException {
        assertOutput("var s = [\"b\", \"a\", \"C\"]; s.sort(); print(s);", "[C,a,b]");
        assertOutput("var n = [[2,1],[1,5],[1,2]]; n.sort(); print(n);", "[[1,2],[1,5],[2,1]]");
        assertOutput("var r = [3, 1.5, 2]; r.sort(function(a, b) { return (a - b) * 0.5; }); print(r);", "[1.5,2,3]");
    }

    @Test
    public void methodCallsThroughThisAreDispatchedToTheMostDerivedClass() throws IOException {
        String classes = """
                class A { public: function who() { return "A"; } function viaName() { return who(); }
                    function viaThis() { return this.who(); } }
                class B : A { public: function who() { return "B:" + super.who(); } }
                class C : B { public: function who() { return "C:" + super.who(); } }
                class D : A { private: function who() { return "D"; } }
                """;
        // a bare name calls the method of the class, this.m the one of the most derived class;
        // private methods of other classes are not overrides
        assertOutput(classes + "print([C().viaThis(), B().viaThis(), A().viaThis(), C().viaName(), D().viaThis()]);",
                "[C:B:A,B:A,A,A,A]");
    }

    @Test
    public void eachCallGetsItsOwnCopyOfAContainerDefault() throws IOException {
        assertOutput("""
                function f(a = [], d = {"k": [1]}) { a.push(1); d["k"].push(2); return [a, d]; }
                print(f()); print(f()); print(f([5]));
                """, "[[1],{k:[1,2]}]\n[[1],{k:[1,2]}]\n[[5,1],{k:[1,2]}]");
    }

    @Test
    public void thisInALambdaIsTheLambda() throws IOException {
        String cls = "class A { public: var x = 1; function get() { return function() { return this.x; }; } }\n";
        Assertions.assertTrue(run(cls + "print(A().get()());").contains("Function has no member 'x'"));
    }
}
