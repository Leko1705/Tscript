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
}
