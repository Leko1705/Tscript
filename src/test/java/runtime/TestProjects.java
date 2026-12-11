package runtime;

import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Writes small Tscript projects to a temporary directory and runs them. */
final class TestProjects {

    private TestProjects() {}

    /**
     * Writes the given source files (file name to source) to a new project whose boot
     * module is {@code main}.
     * @return the project file
     */
    static ProjectFile create(Map<String, String> sources, String... extraLines) throws IOException {
        Path root = Files.createTempDirectory("tscript-test");
        Path src = Files.createDirectories(root.resolve("src"));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = src.resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue());
        }
        List<String> lines = new ArrayList<>(List.of(
                "src " + src,
                "out " + root.resolve("out"),
                "run main",
                "jit off"));
        lines.addAll(List.of(extraLines));
        Path projectFile = root.resolve("project.tsrt");
        Files.writeString(projectFile, String.join("\n", lines) + "\n");
        return ProjectFile.parse(projectFile.toString());
    }

    /** Runs the project and returns everything it printed, followed by its exit code. */
    static String run(ProjectFile project) {
        return captureOutput(() -> ProjectFileRunner.runTscriptProject(project));
    }

    static String run(Map<String, String> sources, String... extraLines) throws IOException {
        return run(create(sources, extraLines));
    }

    /** Runs the program and returns everything it printed (stdout and stderr) and its exit code. */
    static String captureOutput(java.util.function.IntSupplier program) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        PrintStream oldOut = System.out, oldErr = System.err;
        try {
            System.setOut(stream);
            System.setErr(stream);
            int exitCode = program.getAsInt();
            stream.println("exit code: " + exitCode);
        }
        finally {
            System.setOut(oldOut);
            System.setErr(oldErr);
        }
        return buffer.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
