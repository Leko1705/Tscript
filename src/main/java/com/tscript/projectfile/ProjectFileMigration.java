package com.tscript.projectfile;

import com.tscript.library.TscriptLibraries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts a project file of the former format ({@code .tsrt}) to a {@value ProjectFile#FILE_NAME}
 * ({@code tscript migrate}). The paths of the former format are relative to the working directory,
 * those of a {@value ProjectFile#FILE_NAME} to its directory: they are converted.
 */
public final class ProjectFileMigration {

    private ProjectFileMigration() {
    }

    /**
     * @param legacy the {@code .tsrt} file
     * @param workingDirectory the directory its relative paths are relative to
     * @return the written {@value ProjectFile#FILE_NAME}, next to the {@code .tsrt} file
     * @throws IllegalArgumentException if there is a {@value ProjectFile#FILE_NAME} already
     */
    public static Path migrate(Path legacy, Path workingDirectory) throws IOException {
        Path directory = legacy.toAbsolutePath().normalize().getParent();
        Path target = directory.resolve(ProjectFile.FILE_NAME);
        if (Files.exists(target)) throw new IllegalArgumentException(target + " exists already");
        String toml = convert(Files.readAllLines(legacy, StandardCharsets.UTF_8), directory, workingDirectory.toAbsolutePath().normalize());
        Files.writeString(target, toml, StandardCharsets.UTF_8);
        return target;
    }

    /** The {@value ProjectFile#FILE_NAME} of the lines of a {@code .tsrt} file. */
    static String convert(List<String> lines, Path directory, Path workingDirectory) {
        List<String> sources = new ArrayList<>();
        List<String> roots = new ArrayList<>();
        List<String> natives = new ArrayList<>();
        Map<String, String> dependencies = new LinkedHashMap<>();
        String main = null, out = null, inspection = null;
        Boolean jit = null, checkstyle = null;

        for (String line : lines) {
            String[] split = line.strip().split("\\s+");
            if (split.length != 2) continue;
            String value = split[1];
            switch (split[0]) {
                case "src" -> sources.add(path(value, directory, workingDirectory));
                case "out" -> out = path(value, directory, workingDirectory);
                case "inspection" -> inspection = path(value, directory, workingDirectory);
                case "root" -> roots.add(path(value, directory, workingDirectory));
                case "run" -> main = value;
                case "jit" -> jit = value.equalsIgnoreCase("on");
                case "checkstyle" -> checkstyle = value.equalsIgnoreCase("on");
                case "native" -> natives.add(value);
                case "package" -> {
                    String path = path(value, directory, workingDirectory);
                    String name = Path.of(value).getFileName().toString();
                    if (!TscriptLibraries.isIdentifier(name)) name = "package_" + (dependencies.size() + 1);
                    dependencies.put(name, path);
                }
                default -> { }
            }
        }

        StringBuilder toml = new StringBuilder();
        toml.append("[package]\n");
        String name = directory.getFileName() == null ? null : directory.getFileName().toString();
        if (name != null && TscriptLibraries.isIdentifier(name)) toml.append("name = ").append(quote(name)).append('\n');
        toml.append("version = \"0.1.0\"\n");
        if (!(sources.size() == 1 && sources.get(0).equals(TomlProjectFile.DEFAULT_SOURCES))) {
            toml.append("src = ").append(sources.size() == 1 ? quote(sources.get(0)) : array(sources)).append('\n');
        }
        for (String nativeClass : natives) {
            toml.append("# native ").append(nativeClass).append(": a native of the former format, by its Java class. Natives are now\n")
                    .append("# registered by a NativeModule in a jar: natives = [\"libs/natives.jar\"] (see hotwo/writing_native_functions.md)\n");
        }

        if (!dependencies.isEmpty()) {
            toml.append("\n[dependencies]\n");
            dependencies.forEach((dependency, path) ->
                    toml.append(dependency).append(" = { path = ").append(quote(path)).append(" }\n"));
        }

        if (main != null || jit != null) {
            toml.append("\n[run]\n");
            if (main != null) toml.append("main = ").append(quote(main)).append('\n');
            if (jit != null) toml.append("jit = ").append(jit).append('\n');
        }

        toml.append("\n[build]\n");
        toml.append("out = ").append(quote(out != null ? out : TomlProjectFile.DEFAULT_OUTPUT)).append('\n');
        if (inspection != null) toml.append("inspection = ").append(quote(inspection)).append('\n');
        if (checkstyle != null) toml.append("checkstyle = ").append(checkstyle).append('\n');
        if (!roots.isEmpty()) toml.append("roots = ").append(array(roots)).append('\n');
        return toml.toString();
    }

    /** A path of the former format (relative to the working directory) relative to the project file. */
    private static String path(String value, Path directory, Path workingDirectory) {
        Path absolute = workingDirectory.resolve(value).normalize();
        String relative;
        try {
            relative = directory.relativize(absolute).toString();
        }
        catch (IllegalArgumentException e) {
            relative = absolute.toString(); // another drive
        }
        if (relative.isEmpty()) relative = ".";
        return relative.replace('\\', '/');
    }

    private static String array(List<String> values) {
        return "[" + String.join(", ", values.stream().map(ProjectFileMigration::quote).toList()) + "]";
    }

    static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
