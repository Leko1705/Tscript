package com.tscript.intellij.wizard;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The files of a new Tscript project, laid out like the example project of the repository:
 * {@code tscript.toml}, the sources in {@code src} and the compiled modules in {@code out}.
 * The Tscript Development Kit is not copied: the runtime and the IDE provide it.
 */
public final class TscriptProjectTemplate {

    public static final String PROJECT_FILE = com.tscript.projectfile.ProjectFile.FILE_NAME;
    public static final String MAIN_MODULE = "main";
    public static final String MAIN_FILE = "src/" + MAIN_MODULE + ".tscript";
    public static final String OUT_DIR = "out";

    private TscriptProjectTemplate() {
    }

    /** The files of a new project without a name. */
    public static @NotNull Map<String, String> files() {
        return files(null);
    }

    /**
     * The files of a new project (path relative to the project directory to content).
     * @param projectName the name of the project (e.g. its directory), made a valid package name, or null
     */
    public static @NotNull Map<String, String> files(@org.jetbrains.annotations.Nullable String projectName) {
        Map<String, String> files = new LinkedHashMap<>();
        String name = packageName(projectName);
        files.put(PROJECT_FILE, """
                # The Tscript project: paths are relative to this file.

                [package]
                """ + (name == null ? "" : "name = \"" + name + "\"\n") + """
                version = "0.1.0"
                src = "src"

                [dependencies]
                # regex = "1.2"                   an installed package
                # mylib = { path = "../mylib" }   a project in a directory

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

    /** Writes the files of a new project into the directory; existing files are kept. */
    public static void create(@NotNull Path projectDir) throws IOException {
        Files.createDirectories(projectDir);
        Path dirName = projectDir.toAbsolutePath().normalize().getFileName();
        for (Map.Entry<String, String> file : files(dirName == null ? null : dirName.toString()).entrySet()) {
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
    public static @org.jetbrains.annotations.Nullable String packageName(@org.jetbrains.annotations.Nullable String projectName) {
        if (projectName == null) return null;
        String name = projectName.strip().replaceAll("[^A-Za-z0-9_]", "_");
        if (name.isEmpty() || name.chars().allMatch(c -> c == '_')) return null;
        if (Character.isDigit(name.charAt(0))) name = "_" + name;
        return com.tscript.library.TscriptLibraries.isIdentifier(name) ? name : null;
    }
}
