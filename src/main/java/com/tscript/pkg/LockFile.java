package com.tscript.pkg;

import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * {@code tscript.lock}, next to the {@code tscript.toml} of a project: the exact versions (and
 * commits and hashes) that {@code tscript install} installed for the project, so that it installs
 * the same ones on every machine. It is written by {@code tscript install} and meant to be committed.
 * <pre>
 * version = 1
 *
 * [[package]]
 * name = "colors"
 * version = "1.2.0"
 * source = "registry+https://raw.githubusercontent.com/Leko1705/tscript-packages/main/"
 * sha256 = "..."
 * dependencies = ["strings2"]
 * </pre>
 */
public record LockFile(SortedMap<String, Locked> packages) {

    public static final String FILE_NAME = "tscript.lock";
    private static final long FORMAT = 1;

    /** A package of the lock file; {@code sha256} and {@code commit} may be null. */
    public record Locked(String name, String version, String source, String sha256, String commit, List<String> dependencies) {
    }

    /**
     * @return the lock file, or null if there is none
     * @throws IOException if it can not be read or is invalid
     */
    public static LockFile read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return null;
        TomlParseResult toml = Toml.parse(file);
        if (toml.hasErrors()) throw new IOException(file + ": " + toml.errors().get(0).toString());
        Long format = toml.getLong("version");
        if (format == null || format != FORMAT) throw new IOException(file + ": unknown format (version = " + format + "); delete it and run 'tscript install'");
        SortedMap<String, Locked> packages = new TreeMap<>();
        TomlArray array = toml.getArray("package");
        if (array != null) {
            for (int i = 0; i < array.size(); i++) {
                TomlTable t = array.getTable(i);
                String name = t.getString("name"), version = t.getString("version"), source = t.getString("source");
                if (name == null || version == null || source == null) throw new IOException(file + ": a [[package]] needs a name, a version and a source");
                List<String> dependencies = new ArrayList<>();
                TomlArray deps = t.getArray("dependencies");
                if (deps != null) for (int j = 0; j < deps.size(); j++) dependencies.add(deps.getString(j));
                packages.put(name, new Locked(name, version, source, t.getString("sha256"), t.getString("commit"), List.copyOf(dependencies)));
            }
        }
        return new LockFile(packages);
    }

    public void write(Path file) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# Written by 'tscript install': the exact versions of the dependencies of the project.\n");
        sb.append("# Commit it, so that 'tscript install' installs the same versions everywhere.\n");
        sb.append("version = ").append(FORMAT).append('\n');
        for (Locked p : packages.values()) {
            sb.append("\n[[package]]\n");
            sb.append("name = ").append(quote(p.name())).append('\n');
            sb.append("version = ").append(quote(p.version())).append('\n');
            sb.append("source = ").append(quote(p.source())).append('\n');
            if (p.sha256() != null) sb.append("sha256 = ").append(quote(p.sha256())).append('\n');
            if (p.commit() != null) sb.append("commit = ").append(quote(p.commit())).append('\n');
            if (!p.dependencies().isEmpty()) {
                StringJoiner deps = new StringJoiner(", ", "[", "]");
                for (String d : p.dependencies()) deps.add(quote(d));
                sb.append("dependencies = ").append(deps).append('\n');
            }
        }
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, sb);
        Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** A TOML basic string. */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\t' -> sb.append("\\t");
                case '\r' -> sb.append("\\r");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
