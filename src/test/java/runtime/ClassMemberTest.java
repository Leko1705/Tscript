package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Access to the members of classes from outside, as in the reference implementation.
 */
public class ClassMemberTest {

    private static void assertPrints(String expected, String program, String... toml) throws IOException {
        Assertions.assertEquals(expected + "exit code: 0\n", TestProjects.run(Map.of("main.tscript", program), toml));
    }

    @Test
    public void staticMembersCanBeUsedThroughAnInstance() throws IOException {
        assertPrints("""
                1
                2
                5
                10
                7
                7
                """, """
                class A { public: static var s = 1; static function sf() { return s * 2; }
                    function m(o) { return o.s + this.s; } }
                class B : A { }
                var a = A(); var b = B();
                print(a.s); print(a.sf());
                a.s = 5; print(A.s); print(a.m(b));
                b.s = 7; print(A.s); print(b.s);
                """);
    }

    @Test
    public void staticMembersThroughAnInstanceInCompiledLoops() throws IOException {
        assertPrints("""
                100000
                """, """
                class A { public: static var s = 1; static function sf() { return s * 2; } }
                class B : A { public: function n() { return this.s + super.s; } }
                var a = A(); var b = B(); var t = 0;
                for var i in 0:20000 do { t += a.s + a.sf() + b.n(); a.s = 1; b.s = 1; }
                print(t);
                """, "jit = true");
    }

    @Test
    public void nestedClassesBelongToTheirClass() throws IOException {
        assertPrints("""
                5
                4
                19
                <Type A.B>
                1
                2
                """, """
                class A { public: class B { public: var v = 3; constructor(x) { v = x; }
                        static function st() { return s + C().w; } }
                    class C { public: var w = 10; } static var s = 9;
                    function mk() { return B(4); } }
                print(A.B(5).v); print(A().mk().v); print(A.B.st()); print(A.B);
                namespace N { class K { public: class L { public: var w = 1; } } }
                print(N.K.L().w); print(A().B(2).v);
                """);
    }

    @Test
    public void nestedClassesUseTheStaticMembersOfTheEnclosingClasses() throws IOException {
        assertPrints("""
                [P!,A2,100]
                A23
                P!
                1
                6
                6
                """, """
                class P { public: static var s = "P"; }
                class A { private: static var s = 1; static function h() { return 100; }
                  public: static var t = "A";
                  class B : P { public: function f() { s = s + "!"; t = t + 2; return [s, t, h()]; }
                               static function g() { t = t + 3; return t; } }
                  class D : A { public: function q() { return s; } } }
                print(A.B().f()); print(A.B.g()); print(P.s); print(A.D().q());
                namespace N { class K { public: static var z = 5;
                    class L { public: function f() { z += 1; return z; } } } }
                print(N.K.L().f()); print(N.K.z);
                """);
    }

    @Test
    public void nestedClassesCanNotUseInstanceMembersOfTheEnclosingClass() throws IOException {
        String out = TestProjects.run(Map.of("main.tscript", """
                class A { public: var x = 1; class B { public: function f() { return x; } } }
                print(A.B().f());
                """));
        Assertions.assertTrue(out.contains("can not access 'x'"), out);
    }

    @Test
    public void inaccessibleMembersAreSkippedByTheLookup() throws IOException {
        // as in the reference implementation: a private method of a subclass does not hide the
        // public method of its superclass from outside (and does not override it)
        String program = """
                class A { public: var s = "As"; function who() { return "A"; } function viaThis() { return this.who(); } }
                class B : A { public: static var s = "Bs"; private: function who() { return "B"; } }
                var b = B(); var r = null; var n = 0;
                for var i in 0:30000 do { r = [b.who(), b.s, b.viaThis()]; if b.who() == "A" then n += 1; }
                print(r); print(n);
                """;
        String expected = """
                [A,Bs,A]
                30000
                """;
        assertPrints(expected, program);
        assertPrints(expected, program, "jit = true");
        Assertions.assertTrue(TestProjects.run(Map.of("main.tscript", """
                class A { private: function who() { return "A"; } }
                class B : A { private: function who() { return "B"; } }
                B().who();
                """)).contains("who has private access"));
    }
}
