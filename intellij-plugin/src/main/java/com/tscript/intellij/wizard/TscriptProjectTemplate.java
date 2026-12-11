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

    /** The files of a new project (path relative to the project directory to content). */
    public static @NotNull Map<String, String> files() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(PROJECT_FILE, """
                # The Tscript project: paths are relative to this file.

                [package]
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
        for (Map.Entry<String, String> file : files().entrySet()) {
            Path path = projectDir.resolve(file.getKey());
            if (Files.exists(path)) continue;
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue(), StandardCharsets.UTF_8);
        }
    }
}
