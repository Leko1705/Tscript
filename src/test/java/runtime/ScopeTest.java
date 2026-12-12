package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Declarations in scopes, as in the reference implementation.
 */
public class ScopeTest {

    private static String run(String program, String... toml) throws IOException {
        return TestProjects.run(Map.of("main.tscript", program), toml);
    }

    private static void assertPrints(String expected, String program, String... toml) throws IOException {
        Assertions.assertEquals(expected + "exit code: 0\n", run(program, toml));
    }

    @Test
    public void namespacesCanBeReopened() throws IOException {
        assertPrints("""
                1
                2
                4
                3
                11
                """, """
                namespace N { var a = 1; function f() { return a; } namespace M { var x = 1; } }
                namespace N { var b = 2; function g() { return a + b + f(); }
                    namespace M { var z = 2; function h() { return x + z; } }
                    class C { public: function k() { return M.x + b * 5; } } }
                print(N.a); print(N.b); print(N.g()); print(N.M.h()); print(N.C().k());
                """);
    }

    @Test
    public void blocksCanShadowVariables() throws IOException {
        assertPrints("""
                2
                1
                3
                1
                [4501500,100]
                """, """
                var a = 1;
                { var a = 2; print(a); }
                print(a);
                function f() { var b = 1; { var b = 3; print(b); } print(b); }
                f();
                function h() { var s = 0; var a = 100;
                  for var i in 0:3000 do { var a = i; { var a = 1; s += a; } s += a; }
                  return [s, a]; }
                print(h());
                """, "jit = true");
    }

    @Test
    public void redeclarationsInTheSameScopeAreErrors() throws IOException {
        Assertions.assertTrue(run("var a = 1; var a = 2;").contains("'a' already defined"));
        Assertions.assertTrue(run("function f(x) { var x = 1; }").contains("'x' already defined"));
        Assertions.assertTrue(run("namespace N { } var N = 1;").contains("'N' already defined"));
    }

    @Test
    public void namespacesCanContainStatements() throws IOException {
        // reference test ne-7-4 and statements in order with the initializers
        assertPrints("""
                a
                a
                big 9
                M
                [3,10]
                4
                10
                """, """
                namespace N {
                  var a = "a";
                  for var i in 0:2 do {
                    function foo() { print(a); }
                    foo();
                  }
                }
                namespace P {
                  var a = 1;
                  var t = 0;
                  for var i in 0:3 do { var k = i * 2; t += k + a; }
                  if t > 5 then print("big " + t); else print("small");
                  var b = t + 1;
                  namespace M { print("M"); var c = b; }
                  while a < 3 do a += 1;
                  print([a, b]);
                  class K { public: static var s = 4; }
                  print(K.s);
                }
                print(P.M.c);
                """);
    }

    @Test
    public void variablesCanNotBeUsedAboveTheirDeclaration() throws IOException {
        Assertions.assertTrue(run("print(a);\nvar a = 3;").contains("variable 'a' is used before its declaration"));
        Assertions.assertTrue(run("function g() { print(b); var b = 1; }").contains("variable 'b' is used before"));
        Assertions.assertTrue(run("for var i in 0:2 do { if i == 1 then print(q); var q = i; }").contains("variable 'q' is used before"));
        Assertions.assertTrue(run("namespace N { print(a); var a = 1; }").contains("variable 'a' is used before"));
        Assertions.assertTrue(run("a = 2; var a = 1;").contains("variable 'a' is used before"));
        Assertions.assertTrue(run("var a = a;").contains("variable 'a' is used in its own initializer"));
        Assertions.assertTrue(run("var a = 1; { var a = a + 1; }").contains("variable 'a' is used in its own initializer"));
    }

    @Test
    public void functionsClassesAndNamespacesCanBeUsedAboveTheirDeclaration() throws IOException {
        // a variable used above its declaration in a block is the variable outside of it;
        // functions see the variables declared later (null before the declaration ran)
        assertPrints("""
                1
                2
                1
                3
                null
                3
                1
                """, """
                var a = 1;
                { print(a); var a = 2; print(a); }
                print(a);
                print(f()); function f() { return 3; }
                function g() { return c; }
                print(g()); var c = 3; print(g());
                print(N.x); namespace N { var x = 1; }
                """);
    }
}
