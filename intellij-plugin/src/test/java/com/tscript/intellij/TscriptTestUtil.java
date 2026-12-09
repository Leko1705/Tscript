package com.tscript.intellij;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

final class TscriptTestUtil {

    private TscriptTestUtil() {
    }

    /** The repository root (the plugin lives in a sub directory of it). */
    static File repositoryRoot() {
        File dir = new File("").getAbsoluteFile();
        while (dir != null && !new File(dir, "exampleProject").isDirectory()) dir = dir.getParentFile();
        if (dir == null) throw new IllegalStateException("repository root not found");
        return dir;
    }

    /** All Tscript sources of the repository outside of the plugin. */
    static List<Path> repositorySources() throws IOException {
        Path root = repositoryRoot().toPath();
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(p -> p.toString().endsWith(".tscript"))
                    .filter(p -> !p.startsWith(root.resolve("intellij-plugin")))
                    .filter(p -> !p.toString().contains(File.separator + "build" + File.separator))
                    .sorted()
                    .toList();
        }
    }
}
