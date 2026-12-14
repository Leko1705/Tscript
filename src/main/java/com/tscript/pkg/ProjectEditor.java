package com.tscript.pkg;

import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Changes the [dependencies] of a {@code tscript.toml} as text, so that its comments and layout
 * stay as they are: {@code tscript install colors} adds {@code colors = "1.2"}.
 */
public final class ProjectEditor {

    private static final Pattern DEPENDENCIES_HEADER = Pattern.compile("^\\s*\\[\\s*dependencies\\s*]\\s*(#.*)?$");
    private static final Pattern TABLE_HEADER = Pattern.compile("^\\s*\\[.*");

    private ProjectEditor() {
    }

    /**
     * Sets a dependency: replaces its line in [dependencies], or adds it (and the table).
     * @param value a TOML value, e.g. {@code "1.2"} or {@code { git = "...", tag = "v1.0" }}
     */
    public static void setDependency(Path projectFile, String name, String value) throws IOException {
        String text = Files.readString(projectFile);
        String changed = setDependency(text, name, value);
        TomlParseResult check = Toml.parse(changed);
        if (check.hasErrors()) throw new IOException("can not add '" + name + "' to " + projectFile + ": " + check.errors().get(0));
        Files.writeString(projectFile, changed);
    }

    /** {@link #setDependency(Path, String, String)} for the text of a project file. */
    public static String setDependency(String text, String name, String value) {
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = new ArrayList<>(List.of(text.split("\r?\n", -1)));
        boolean endsWithNewline = text.endsWith("\n");
        if (endsWithNewline) lines.remove(lines.size() - 1);
        String entry = name + " = " + value;
        Pattern key = Pattern.compile("^\\s*(\"?)" + Pattern.quote(name) + "\\1\\s*=.*");

        int header = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (DEPENDENCIES_HEADER.matcher(lines.get(i)).matches()) {
                header = i;
                break;
            }
        }
        if (header < 0) {
            if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) lines.add("");
            lines.add("[dependencies]");
            lines.add(entry);
        }
        else {
            int end = lines.size();
            for (int i = header + 1; i < lines.size(); i++) {
                if (TABLE_HEADER.matcher(lines.get(i)).matches()) {
                    end = i;
                    break;
                }
            }
            int existing = -1, last = header;
            for (int i = header + 1; i < end; i++) {
                String line = lines.get(i);
                if (key.matcher(line).matches()) existing = i;
                if (!line.isBlank() && !line.strip().startsWith("#")) last = i;
            }
            if (existing >= 0) lines.set(existing, entry);
            else lines.add(last + 1, entry);
        }
        return String.join(newline, lines) + newline;
    }

    /**
     * Removes a dependency (its line in [dependencies]).
     * @return false if [dependencies] has no line of it
     */
    public static boolean removeDependency(Path projectFile, String name) throws IOException {
        String text = Files.readString(projectFile);
        String changed = removeDependency(text, name);
        if (changed == null) return false;
        Files.writeString(projectFile, changed);
        return true;
    }

    static String removeDependency(String text, String name) {
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = new ArrayList<>(List.of(text.split("\r?\n", -1)));
        Pattern key = Pattern.compile("^\\s*(\"?)" + Pattern.quote(name) + "\\1\\s*=.*");
        boolean inDependencies = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (TABLE_HEADER.matcher(line).matches()) inDependencies = DEPENDENCIES_HEADER.matcher(line).matches();
            else if (inDependencies && key.matcher(line).matches()) {
                lines.remove(i);
                return String.join(newline, lines);
            }
        }
        return null;
    }

    /** The value of a dependency of the registry: {@code "1.2"}. */
    public static String registryValue(String version) {
        return LockFile.quote(version);
    }

    /** The value of a dependency of a source: an inline table. */
    public static String sourceValue(Source source, Path projectDirectory) {
        return switch (source) {
            case Source.Registry r -> throw new IllegalArgumentException("a dependency of the registry is a version");
            case Source.Git git -> "{ git = " + LockFile.quote(git.url())
                    + (git.tag() != null ? ", tag = " + LockFile.quote(git.tag()) : "")
                    + (git.rev() != null ? ", rev = " + LockFile.quote(git.rev()) : "")
                    + (git.branch() != null ? ", branch = " + LockFile.quote(git.branch()) : "") + " }";
            case Source.Url url -> "{ url = " + LockFile.quote(url.url()) + (url.sha256() != null ? ", sha256 = " + LockFile.quote(url.sha256()) : "") + " }";
            case Source.Local local -> {
                Path path = local.path();
                String relative;
                try {
                    relative = projectDirectory.toAbsolutePath().normalize().relativize(path.toAbsolutePath().normalize()).toString();
                }
                catch (IllegalArgumentException e) {
                    relative = path.toAbsolutePath().toString(); // another drive
                }
                yield "{ path = " + LockFile.quote(relative.replace('\\', '/')) + " }";
            }
        };
    }
}
