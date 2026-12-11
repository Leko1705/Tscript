import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import com.tscript.cli.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The command line tools: tscriptc compiles, tscript runs a module or a project file, with and
 * without the console debugger. The runs use a small program that terminates (the example
 * project is a game that runs until its window is closed); the debugger reads its commands
 * from a scripted standard input.
 */
@Timeout(60)
public class CLITest {

    private static final String PROGRAM = """
            var sum = 0;
            for var i in 1:5 do sum += i;
            print("sum: " + sum);
            """;

    @TempDir
    Path dir;

    private Path src, out;

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectories(dir.resolve("src"));
        out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src.resolve("main.tscript"), PROGRAM);
        Files.writeString(dir.resolve("tscript.toml"), "[run]\nmain = \"main\"\n");
    }

    @Test
    void testTscriptCompilerCLI() {
        runTscriptc("-f", "exampleProject/src/test.tscript", "-o", out.toString());
        Assertions.assertTrue(Files.exists(out.resolve("test.tscriptc")), "no compiled module written");
    }

    @Test
    void testTscriptCompilerCLIInspect() {
        runTscriptc("-f", "exampleProject/src/test.tscript", "-o", out.toString(), "-i");
        Assertions.assertTrue(Files.exists(out.resolve("test.tscripti")), "no readable bytecode written");
    }

    @Test
    void testTscriptRunnerCLI() {
        runTscriptc("-f", src.resolve("main.tscript").toString(), "-o", out.toString());
        String output = runTscriptRunner("", "run", "-m", "main", "-r", out.toString());
        Assertions.assertTrue(output.contains("sum: 10"), output);
    }

    @Test
    void testTscriptRunnerCLIDebug() {
        runTscriptc("-f", src.resolve("main.tscript").toString(), "-o", out.toString());
        String output = runTscriptRunner("resume\n", "run", "-m", "main", "-r", out.toString(), "-d");
        Assertions.assertTrue(output.contains("stopped (pause)"), output);
        Assertions.assertTrue(output.contains("sum: 10"), output);
    }

    @Test
    void testTscriptRunnerCLIProjectExec() {
        String output = runTscriptRunner("", "run", dir.resolve("tscript.toml").toString());
        Assertions.assertTrue(output.contains("sum: 10"), output);
        output = runTscriptRunner("", "run", dir.toString());
        Assertions.assertTrue(output.contains("sum: 10"), "a project directory: " + output);
    }

    @Test
    void testTscriptRunnerCLIFindsTheProjectFile() {
        String oldDir = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", src.toString());
            String output = runTscriptRunner("", "run");
            Assertions.assertTrue(output.contains("sum: 10"), output);
        }
        finally {
            System.setProperty("user.dir", oldDir);
        }
    }

    @Test
    void testTscriptWithoutRunDoesNotRun() {
        String oldDir = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", dir.toString());
            String output = runTscriptRunner("");
            Assertions.assertFalse(output.contains("sum: 10"), output);
            Assertions.assertTrue(output.contains("run"), "the usage names the run command: " + output);
            output = runTscriptRunner("", "run", "src/..");
            Assertions.assertTrue(output.contains("sum: 10"), "a path relative to the working directory: " + output);
        }
        finally {
            System.setProperty("user.dir", oldDir);
        }
    }

    @Test
    void testTscriptRunnerCLIFormerProjectFile() throws IOException {
        Path legacy = dir.resolve("legacy.tsrt");
        Files.writeString(legacy, "src " + src + "\nout " + out + "\n\nrun main\n");
        String output = runTscriptRunner("", "run", legacy.toString());
        Assertions.assertTrue(output.contains("sum: 10"), output);
        Assertions.assertTrue(output.contains("'tscript migrate " + legacy + "' converts it to tscript.toml"), output);
    }

    @Test
    void testTscriptMigrate() throws IOException {
        Path project = Files.createDirectories(dir.resolve("old"));
        Path legacy = project.resolve("project.tsrt");
        Files.writeString(legacy, "src " + src + "\nout " + project.resolve("out") + "\n\nrun main\n");
        String output = runTscriptRunner("", "migrate", legacy.toString());
        Assertions.assertTrue(output.contains("written " + project.resolve("tscript.toml")), output);
        output = runTscriptRunner("", "run", project.toString());
        Assertions.assertTrue(output.contains("sum: 10"), output);
    }

    @Test
    void testTscriptRunnerCLIProjectExecDebug() {
        String output = runTscriptRunner("resume\n", "run", dir.resolve("tscript.toml").toString(), "-d");
        Assertions.assertTrue(output.contains("stopped (pause)"), output);
        Assertions.assertTrue(output.contains("sum: 10"), output);
    }


    private void runTscriptc(String... args) {
        Assertions.assertEquals(0, new picocli.CommandLine(new tscriptc()).execute(args));
    }

    /** Runs tscript with the given standard input and returns what it printed. */
    private String runTscriptRunner(String input, String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        InputStream oldIn = System.in;
        PrintStream oldOut = System.out, oldErr = System.err;
        try {
            System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(stream);
            System.setErr(stream);
            int exitCode = new picocli.CommandLine(new tscript()).execute(args);
            Assertions.assertEquals(0, exitCode, buffer.toString(StandardCharsets.UTF_8));
        }
        finally {
            System.setIn(oldIn);
            System.setOut(oldOut);
            System.setErr(oldErr);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
