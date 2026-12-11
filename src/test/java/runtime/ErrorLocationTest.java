package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The lines (and files) in the stack traces of runtime errors. */
public class ErrorLocationTest {

    @Test
    public void loopConditionsReportTheirOwnLine() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                var i = 0;
                function c() { if i == 1 then error("c"); return true; }
                while c() do {
                    i += 1;
                    print(i);
                }
                """));
        Assertions.assertTrue(output.contains("\tin __main__ (line: 3; module: main)"), output);
    }

    @Test
    public void doWhileConditionAndCodeAfterBranches() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                var i = 0;
                do {
                    i += 1;
                    if i == 1 then {
                        i = 1;
                    }
                }
                while i < [1];
                """));
        Assertions.assertTrue(output.contains("\tin __main__ (line: 8; module: main)"), output);
    }

    @Test
    public void codeOfIncludedFilesReportsTheirFile() throws IOException {
        String output = TestProjects.run(Map.of(
                "main.tscript", """
                        include "lib/lib.tscript";

                        function mine(x) {
                            return K.go(x);
                        }
                        mine(1);
                        """,
                "lib/lib.tscript", """
                        # the library

                        function libFail(x) {
                            error("lib");
                        }
                        class K { public: static function go(x) {
                            return libFail(x);
                        } }
                        """));
        Matcher fail = Pattern.compile("\tin libFail \\(line: 4; module: main; file: (.*)lib\\.tscript\\)").matcher(output);
        Assertions.assertTrue(fail.find(), output);
        Assertions.assertTrue(output.contains("\tin K.go (line: 7; module: main; file: "), output);
        Assertions.assertTrue(output.contains("\tin mine (line: 4; module: main)\n"), output);
        Assertions.assertTrue(output.contains("\tin __main__ (line: 6; module: main)\n"), output);
    }
}
