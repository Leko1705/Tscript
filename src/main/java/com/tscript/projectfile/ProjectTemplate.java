package com.tscript.projectfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The files of a new Tscript project, as {@code tscript init} and the project wizard of the IDE
 * create them: {@code tscript.toml}, the sources in {@code src}, the compiled modules in {@code out}
 * and a {@code .gitignore} that leaves {@code out} out of a git repository.
 * The Tscript Development Kit is not copied: the runtime and the IDE provide it.
 */
public final class ProjectTemplate {

    public static final String PROJECT_FILE = ProjectFile.FILE_NAME;
    public static final String MAIN_MODULE = "main";
    public static final String MAIN_FILE = "src/" + MAIN_MODULE + ".tscript";
    public static final String OUT_DIR = "out";

    private ProjectTemplate() {
    }

    /** The files of a new project without a name. */
    public static Map<String, String> files() {
        return files(null);
    }

    /**
     * The files of a new project (path relative to the project directory to content).
     * @param projectName the name of the project (e.g. its directory), made a valid package name, or null
     */
    public static Map<String, String> files(String projectName) {
        Map<String, String> files = new LinkedHashMap<>();
        String name = packageName(projectName);
        files.put(PROJECT_FILE, """
                # The Tscript project: paths are relative to this file.

                [package]
                """ + (name == null ? "" : "name = \"" + name + "\"\n") + """
                version = "0.1.0"
                src = "src"

                # The packages this project uses. 'tscript install' (and 'tscript run') installs them
                # into .tscript/packages; the builtin modules (e.g. threading, json) need no entry.
                #
                # Packages without a source come from the package registry of Tscript. All available
                # packages, with their versions, are listed at
                """ + "#   " + com.tscript.pkg.PackageRegistry.BROWSE_URL + "\n" + """
                # (another registry, e.g. of a course, is set with the variable TSCRIPT_REGISTRY).
                # The IDE completes their names and versions here.
                [dependencies]
                # colors = "1.2"                                    a package of the registry: 'tscript install colors'
                # geometry = { git = "https://github.com/ada/geometry", tag = "v1.0" }
                #                                                   a git repository (or rev = "...", branch = "...")
                # mylib = { path = "../mylib" }                     a project in a directory

                [run]
                main = "main"
                jit = true

                [build]
                out = "out"
                inspection = "out/inspect"
                """);
        files.put(MAIN_FILE, """
                #*
                 * Greets someone.
                 *
                 * - `name`: who to greet
                 *#
                function greet(name) {
                    print("Hello, " + name + "!");
                }

                greet("Tscript");
                """);
        files.put(".gitignore", OUT_DIR + "/\n");
        return files;
    }

    /** Writes the files of a new project, named after the directory, into it; existing files are kept. */
    public static void create(Path projectDir) throws IOException {
        Path dirName = projectDir.toAbsolutePath().normalize().getFileName();
        create(projectDir, dirName == null ? null : dirName.toString());
    }

    /** Writes the files of a new project with the given name into the directory; existing files are kept. */
    public static void create(Path projectDir, String projectName) throws IOException {
        Files.createDirectories(projectDir);
        for (Map.Entry<String, String> file : files(projectName).entrySet()) {
            Path path = projectDir.resolve(file.getKey());
            if (Files.exists(path)) continue;
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue(), StandardCharsets.UTF_8);
        }
    }

    /**
     * A valid package name (letters, digits and _, not starting with a digit) for a project name:
     * {@code my-game} is {@code my_game}; null if nothing is left.
     */
    public static String packageName(String projectName) {
        if (projectName == null) return null;
        String name = projectName.strip().replaceAll("[^A-Za-z0-9_]", "_");
        if (name.isEmpty() || name.chars().allMatch(c -> c == '_')) return null;
        if (Character.isDigit(name.charAt(0))) name = "_" + name;
        return com.tscript.library.TscriptLibraries.isIdentifier(name) ? name : null;
    }
}
