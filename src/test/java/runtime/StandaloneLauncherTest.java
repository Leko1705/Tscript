package runtime;

import com.tscript.cli.StandaloneLauncher;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

/** A program packaged as by "Export as Runnable JAR" (the resources of a class loader) is extracted and run. */
public class StandaloneLauncherTest {

    @Test
    public void packagedProgramRuns() throws Exception {
        Path jarRoot = Files.createTempDirectory("tscript-jar");
        Path base = Files.createDirectories(jarRoot.resolve(StandaloneLauncher.BASE));
        Path files = Files.createDirectories(jarRoot.resolve(StandaloneLauncher.FILES));
        Files.createDirectories(files.resolve("src/lib"));
        Files.writeString(files.resolve("src/main.tscript"), "import util;\nprint(util.twice(21));\n");
        Files.writeString(files.resolve("src/lib/util.tscript"), "module util;\nfunction twice(x) { return 2 * x; }\n");
        Files.writeString(base.resolve("files.txt"), "src/main.tscript\nsrc/lib/util.tscript\n");
        Files.writeString(base.resolve("tscript.toml"), "[run]\nmain = \"main\"\njit = false\n");

        try (URLClassLoader loader = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            String output = TestProjects.captureOutput(() -> StandaloneLauncher.run(loader));
            Assertions.assertEquals("42\nexit code: 0\n", output);
        }
    }

    /** JARs exported before tscript.toml contain a project.tsrt. */
    @Test
    public void packagedProgramOfTheFormerFormatRuns() throws Exception {
        Path jarRoot = Files.createTempDirectory("tscript-jar");
        Path base = Files.createDirectories(jarRoot.resolve(StandaloneLauncher.BASE));
        Path files = Files.createDirectories(jarRoot.resolve(StandaloneLauncher.FILES));
        Files.createDirectories(files.resolve("src/lib"));
        Files.writeString(files.resolve("src/main.tscript"), "import util;\nprint(util.twice(21));\n");
        Files.writeString(files.resolve("src/lib/util.tscript"), "module util;\nfunction twice(x) { return 2 * x; }\n");
        Files.writeString(base.resolve("files.txt"), "src/main.tscript\nsrc/lib/util.tscript\n");
        Files.writeString(base.resolve("project.tsrt"), "src ${APP}/src\nout ${APP}/out\nrun main\njit off\n");

        try (URLClassLoader loader = new URLClassLoader(new URL[]{jarRoot.toUri().toURL()}, null)) {
            String output = TestProjects.captureOutput(() -> StandaloneLauncher.run(loader));
            Assertions.assertEquals("42\nexit code: 0\n", output);
        }
    }
}
