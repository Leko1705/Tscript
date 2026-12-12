package runtime;

import com.tscript.compiler.tools.TscriptTranspiler;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Programs transpiled for the web version compute what the original programs compute. */
public class WebTranspilerTest {

    private static String toWeb(String program) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new TscriptTranspiler(true).run(new ByteArrayInputStream(program.getBytes(StandardCharsets.UTF_8)), out, null);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void assertSameOutput(String program) throws IOException {
        String expected = TestProjects.run(Map.of("main.tscript", program));
        String web = toWeb(program);
        Assertions.assertTrue(expected.endsWith("exit code: 0\n"), expected);
        Assertions.assertEquals(expected, TestProjects.run(Map.of("main.tscript", web)), web);
    }

    @Test
    public void shiftsBecomeArithmetic() throws IOException {
        String web = toWeb("var x = 5 << 2; var y = -20 >> 1;");
        Assertions.assertFalse(web.contains("<<") || web.contains(">>"), web);
        assertSameOutput("print(5 << 2); print(-20 >> 1); print(7 >> 1); print(-7 >> 1);");
    }

    @Test
    public void unsignedShiftBecomesAFunction() throws IOException {
        String web = toWeb("print(-8 >>> 1);");
        Assertions.assertFalse(web.contains(">>>"), web);
        Assertions.assertTrue(web.startsWith("function tscript_unsignedShiftRight(x, n)"), web);
        Assertions.assertFalse(toWeb("print(-8 >> 1);").contains("tscript_unsignedShiftRight"));
    }

    @Test
    public void unsignedShiftComputesTheSameValues() throws IOException {
        assertSameOutput("""
                var values = [0, 1, -1, 2, -2, 7, -8, 123456789, -123456789, 2147483647,
                              -2147483647 - 1, 1073741824, -1073741824];
                var shifts = [0, 1, 2, 3, 15, 16, 29, 30, 31, 32, 33, 63, -1];
                for var x in values do for var n in shifts do print(x >>> n);
                var seed = 12345;
                for var i in 0:500 do {
                    seed = seed * 1103515245 + 12345;
                    print(seed >>> (i % 40));
                }
                """);
    }

    @Test
    public void compoundAssignmentsStayCompound() throws IOException {
        String web = toWeb("var a = [1]; a[0] += 2; a[0] ^= 2;");
        Assertions.assertTrue(web.contains("a[0] += 2") && web.contains("a[0] ^= 2"), web);
        assertSameOutput("""
                var a = [10, 20];
                function f(x) { print(x); return x; }
                a[f(1)] += f(5);
                a[f(0)] //= 3;
                print(a);
                var x = 5; x <<= 2; print(x); x >>= 1; print(x); x >>>= 1; print(x);
                """);
    }

    @Test
    public void membersKeepTheirVisibilityAndStatic() throws IOException {
        assertSameOutput("""
                class A {
                public:
                    var x = 1, y = 2;
                    static var count = 0;
                    static function make() { count += 1; return A(); }
                    function sum() { return x + y + hidden(); }
                private:
                    var secret = 3;
                    function hidden() { return secret; }
                }
                var a = A.make(); A.make();
                print(a.sum()); print(A.count); print(a.x);
                """);
    }
}
