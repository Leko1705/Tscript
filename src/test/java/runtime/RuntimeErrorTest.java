package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

public class RuntimeErrorTest {

    @Test
    public void errorsOfBuiltinsCanBeCaught() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                module main;
                try error("boom"); catch var e do print("caught " + e);
                try "abc".find(1); catch var e do print("caught");
                print("after");
                """));
        Assertions.assertEquals("caught boom\ncaught\nafter\nexit code: 0\n", output);
    }

    @Test
    public void uncaughtErrorsOfBuiltinsEndTheProgramWithAStackTrace() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                module main;
                function f() { error("boom"); }
                f();
                print("not reached");
                """));
        Assertions.assertTrue(output.matches("(?s)error in [^:]+: boom\n\tin error \\(native\\)\n\tin f \\(line: 2; module: main\\)\n.*exit code: 1\n"), output);
        Assertions.assertFalse(output.contains("not reached"), output);
        Assertions.assertFalse(output.contains("Exception"), output);
    }

    @Test
    public void modulesCanBeImported() throws IOException {
        String output = TestProjects.run(Map.of(
                "main.tscript", """
                        module main;
                        import lib;
                        from lib import twice;
                        print(lib.twice(21));
                        print(twice(2));
                        """,
                "lib.tscript", """
                        module lib;
                        print("loading lib");
                        function twice(x) { return 2 * x; }
                        """));
        Assertions.assertEquals("loading lib\n42\n4\nexit code: 0\n", output);
    }
}
