package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * An assignment is a statement, as in the reference implementation: it can not be chained or
 * used as a value.
 */
public class AssignmentTest {

    private static String run(String program) throws IOException {
        return TestProjects.run(Map.of("main.tscript", program));
    }

    private static void assertNotAnExpression(String program, int line) throws IOException {
        String output = run(program);
        Assertions.assertTrue(output.startsWith("compile error: an assignment is a statement and can not be used as a value"), output);
        Assertions.assertTrue(output.contains("line: " + line), output);
        Assertions.assertFalse(output.endsWith("exit code: 0\n"), output);
    }

    @Test
    public void chainedAssignmentsAreCompileErrors() throws IOException {
        assertNotAnExpression("var x; var y;\nx = y = 1;", 2);
        assertNotAnExpression("var x; var a = [0];\n\nx = a[0] = 1;", 3);
        assertNotAnExpression("var x; var a = [0];\na[0] = x = 1;", 2);
        assertNotAnExpression("var x; var a = [0];\na[0] = a[0] = 1;", 2);
        assertNotAnExpression("var x; var y;\nx += y = 1;", 2);
        assertNotAnExpression("class C { public: var f; }\nvar c = C(); var x;\nc.f = x = 1;", 3);
    }

    @Test
    public void assignmentsAreNoValues() throws IOException {
        assertNotAnExpression("var x;\nif (x = true) then print(1);", 2);
        assertNotAnExpression("var x;\nvar y = (x = 2);", 2);
        assertNotAnExpression("var x;\nprint([x = 2]);", 2);
        assertNotAnExpression("function f() {\n  var x;\n  return x = 1;\n}", 3);
    }

    @Test
    public void assignmentStatementsStillWork() throws IOException {
        Assertions.assertEquals("1\n[2]\n3\n4\n5\nexit code: 0\n", run("""
                var x; var a = [0];
                x = 1; print(x);
                a[0] = 2; print(a);
                class C { public: var f; static var s; constructor() { this.f = 3; } }
                var c = C(); print(c.f);
                c.f = 4; print(c.f);
                C.s = 5; print(C.s);
                """));
    }
}
