package com.tscript.cli;

import com.tscript.library.TscriptLibraries;
import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;
import com.tscript.runtime.view.GraphicsContext;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs a Tscript program that is packaged in a runnable JAR together with the runtime
 * (see the IDE's "Export as Runnable JAR"). The JAR contains, besides the runtime:
 * <pre>
 * tscript-app/tscript.toml   the project file, paths are relative to tscript-app/files
 *                            (or project.tsrt, of the former format, whose paths start with ${APP})
 * tscript-app/files.txt      the files of the program, one path (relative to tscript-app/files) per line
 * tscript-app/files/...      the sources of the program and of its packages (e.g. the tdk)
 * tscript-app/files/libs/... the packages of the library roots the program uses (with their jars)
 * </pre>
 * If the program uses packages of library roots, the exported ones replace the library roots of
 * the machine it runs on ({@code TSCRIPT_HOME}, {@code TSCRIPT_PATH}).
 * The files are extracted to a temporary directory (which replaces ${APP}) and the project
 * is compiled and run as by the command line runtime.
 */
public final class StandaloneLauncher {

    public static final String BASE = "tscript-app/";
    public static final String PROJECT_FILE = BASE + ProjectFile.FILE_NAME;
    /** the project file of the former format, of JARs exported before */
    public static final String LEGACY_PROJECT_FILE = BASE + "project.tsrt";
    public static final String FILE_LIST = BASE + "files.txt";
    public static final String FILES = BASE + "files/";
    public static final String APP_PLACEHOLDER = "${APP}";
    /** the directory in the files with the exported packages of the library roots */
    public static final String LIBRARIES = "libs";

    private StandaloneLauncher() {
    }

    public static void main(String[] args) {
        int exitCode = run(StandaloneLauncher.class.getClassLoader());
        GraphicsContext.awaitWindowsClosed();
        System.exit(exitCode);
    }

    /** Extracts and runs the program packaged in the resources of the class loader. */
    public static int run(ClassLoader resources) {
        Path directory;
        try {
            directory = Files.createTempDirectory("tscript-app");
        }
        catch (IOException e) {
            System.err.println("can not create a temporary directory: " + e.getMessage());
            return 1;
        }
        try {
            String project = read(resources, PROJECT_FILE);
            boolean legacy = project == null;
            if (legacy) project = read(resources, LEGACY_PROJECT_FILE);
            String files = read(resources, FILE_LIST);
            if (project == null || files == null) {
                System.err.println("this JAR contains no Tscript program (" + PROJECT_FILE + " is missing)");
                return 1;
            }
            for (String file : files.split("\n")) {
                if (file.isBlank()) continue;
                Path target = directory.resolve(file.trim()).normalize();
                if (!target.startsWith(directory)) continue;
                Files.createDirectories(target.getParent());
                try (InputStream in = resources.getResourceAsStream(FILES + file.trim())) {
                    if (in != null) Files.copy(in, target);
                }
            }
            String appPath = directory.toAbsolutePath().toString();
            Path projectFile = directory.resolve(legacy ? "project.tsrt" : ProjectFile.FILE_NAME);
            Files.writeString(projectFile, legacy ? project.replace(APP_PLACEHOLDER, appPath) : project, StandardCharsets.UTF_8);
            Path libraries = directory.resolve(LIBRARIES);
            if (Files.isDirectory(libraries)) {
                System.setProperty(TscriptLibraries.HOME_PROPERTY, "");
                System.setProperty(TscriptLibraries.PATH_PROPERTY, libraries.toAbsolutePath().toString());
            }
            ProjectFile parsed = ProjectFile.parse(projectFile.toString());
            return ProjectFileRunner.runTscriptProject(parsed);
        }
        catch (IOException e) {
            System.err.println("can not extract the program: " + e.getMessage());
            return 1;
        }
        finally {
            deleteRecursively(directory);
        }
    }

    private static String read(ClassLoader resources, String name) throws IOException {
        try (InputStream in = resources.getResourceAsStream(name)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void deleteRecursively(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            List<Path> all = paths.sorted(Comparator.reverseOrder()).toList();
            for (Path path : all) Files.deleteIfExists(path);
        }
        catch (IOException | UncheckedIOException ignored) {
        }
    }
}
