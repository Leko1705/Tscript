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
 * {@code project.tsrt}, the sources in {@code src} and the compiled modules in {@code out}.
 * The Tscript Development Kit is not copied: the IDE provides it (External Libraries).
 */
public final class TscriptProjectTemplate {

    public static final String PROJECT_FILE = "project.tsrt";
    public static final String MAIN_MODULE = "main";
    public static final String MAIN_FILE = "src/" + MAIN_MODULE + ".tscript";
    public static final String OUT_DIR = "out";

    private TscriptProjectTemplate() {
    }

    /** The files of a new project (path relative to the project directory to content). */
    public static @NotNull Map<String, String> files() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(PROJECT_FILE, """
                # Tscript project file: paths are relative to the working directory of the run
                # (the project directory). The Tscript Development Kit (module 'std') is provided by
                # the IDE; outside of it, add it with 'package <tdk directory>' or 'tscript --package <tdk directory>'.

                src src
                out out
                inspection out/inspect

                run main

                jit on
                """);
        files.put(MAIN_FILE, """
                module main;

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
