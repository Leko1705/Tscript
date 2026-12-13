package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * A function is shown with its context: the namespaces, classes and functions it is declared in.
 * Anonymous functions are named after their line ({@code anonymous:3}).
 */
public class FunctionNameTest {

    private static String run(String program) throws IOException {
        return TestProjects.run(Map.of("main.tscript", program));
    }

    @Test
    public void functionsAreQualifiedWithTheirContext() throws IOException {
        Assertions.assertEquals("""
                <Function top>
                <Function N.f>
                <Function N.M.g>
                <Function N.K.k>
                <Function A.m>
                <Function A.s>
                <Function outer.inner>
                <Function outer.inner.anonymous:4>
                <Function anonymous:5>
                <Function B.f.anonymous:6>
                exit code: 0
                """, run("""
                function top() {} namespace N { function f() {} namespace M { function g() {} } class K { public: function k() {} } }
                class A { public: function m() {} static function s() {} }
                function outer() {
                    function inner() { return function() {}; } return [inner, inner()]; }
                var l = function() {};
                class B { public: function f() { return function() {}; } }
                print(top); print(N.f); print(N.M.g); print(N.K().k); print(A().m); print(A.s);
                var o = outer(); print(o[0]); print(o[1]); print(l); print(B().f());
                """));
    }

    @Test
    public void nativeFunctionsAreQualified() throws IOException {
        Assertions.assertEquals("""
                <Function print>
                <Function math.sin>
                <Function Array.push>
                <Function String.size>
                exit code: 0
                """, run("""
                print(print); print(math.sin); print([1].push); print("a".size);
                """));
    }

    @Test
    public void stackTracesShowTheQualifiedNames() throws IOException {
        String out = run("""
                namespace N { function bad() { return function() { var x = 1 // 0; }; } }
                N.bad()();
                """);
        Assertions.assertTrue(out.contains("in N.bad.anonymous:1 (line: 1"), out);
    }
}
