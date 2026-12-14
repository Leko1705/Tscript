package com.tscript.pkg;

import com.tscript.library.TscriptLibraries;
import com.tscript.projectfile.ProjectFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * How a package (a project with a {@code tscript.toml}) is laid out in {@code TSCRIPT_HOME/packages}:
 * a package keeps its modules in {@code src/<name>/} (imported as {@code import name;} through
 * {@code src/<name>/__init__.tscript}, and {@code import name.x;}) or in {@code src/<name>.tscript},
 * so that installing it adds exactly one name. Its {@code natives} jars are copied into the package
 * folder ({@code <name>/natives/}), or next to a single-file module as {@code <name>.jar}.
 * @param files the files to install: their path in the package root ({@code colors/__init__.tscript}) to the file of the project
 * @param natives the jars among them
 */
public record PackageLayout(String name, Version version, SortedMap<String, Path> files, List<String> natives) {

    /**
     * @param manifest the project file of the package
     * @param expectedName the name the package is installed as, or null for its own name
     * @throws IllegalArgumentException if the project is no installable package
     */
    public static PackageLayout of(ProjectFile.Manifest manifest, String expectedName) throws IOException {
        String name = manifest.info().name();
        Path toml = manifest.file();
        if (name == null) throw new IllegalArgumentException(toml + ": a package needs a name ([package] name = \"...\")");
        if (expectedName != null && !name.equals(expectedName)) {
            throw new IllegalArgumentException(toml + ": the package is '" + name + "', not '" + expectedName + "'");
        }
        Version version = Version.tryParse(manifest.info().version());
        if (manifest.sources().size() != 1) throw new IllegalArgumentException(toml + ": a package has exactly one source directory ('src' of [package])");
        Path src = manifest.sources().get(0);
        if (!Files.isDirectory(src)) throw new IllegalArgumentException(toml + ": the source directory " + src + " does not exist");

        Path folder = src.resolve(name), single = src.resolve(name + TscriptLibraries.EXTENSION);
        boolean isFolder = Files.isDirectory(folder), isSingle = Files.isRegularFile(single);
        String hint = "a package keeps its modules in " + src.getFileName() + "/" + name + "/ (with an __init__.tscript for 'import "
                + name + ";') or in " + src.getFileName() + "/" + name + ".tscript";
        if (isFolder && isSingle) throw new IllegalArgumentException(toml + ": both " + folder + " and " + single + " exist: " + hint);
        if (!isFolder && !isSingle) throw new IllegalArgumentException(toml + ": the package has no modules: " + hint);
        try (Stream<Path> children = Files.list(src)) {
            for (Path child : children.sorted().toList()) {
                if (child.equals(folder) || child.equals(single) || child.equals(src.resolve(name + ".jar"))) continue;
                if (isModuleOrFolderOfModules(child)) {
                    throw new IllegalArgumentException(toml + ": " + src.relativize(child) + " is outside of the package: " + hint);
                }
            }
        }

        SortedMap<String, Path> files = new TreeMap<>();
        if (isFolder) {
            try (Stream<Path> walk = Files.walk(folder)) {
                for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                    Path relative = folder.relativize(file);
                    if (hidden(relative)) continue;
                    files.put(name + "/" + slashes(relative), file);
                }
            }
        }
        else {
            files.put(name + TscriptLibraries.EXTENSION, single);
            Path jar = src.resolve(name + ".jar");
            if (Files.isRegularFile(jar)) files.put(name + ".jar", jar);
        }
        for (Path jar : manifest.natives()) {
            if (!Files.isRegularFile(jar)) throw new IllegalArgumentException(toml + ": the jar " + jar + " of 'natives' does not exist");
            if (isFolder && jar.toAbsolutePath().normalize().startsWith(folder.toAbsolutePath().normalize())) continue; // copied already
            String target = isFolder ? name + "/natives/" + jar.getFileName() : name + ".jar";
            if (files.containsKey(target)) {
                throw new IllegalArgumentException(toml + ": " + (isFolder ? "two jars of 'natives' are called " + jar.getFileName()
                        : "a single-file module has one jar of natives: make the package a folder (" + name + "/__init__.tscript) for more"));
            }
            files.put(target, jar);
        }
        List<String> natives = files.keySet().stream().filter(f -> f.endsWith(".jar")).toList();
        return new PackageLayout(name, version, Collections.unmodifiableSortedMap(files), natives);
    }

    private static boolean isModuleOrFolderOfModules(Path path) throws IOException {
        if (Files.isRegularFile(path)) return path.getFileName().toString().endsWith(TscriptLibraries.EXTENSION);
        if (!Files.isDirectory(path) || path.getFileName().toString().startsWith(".")) return false;
        try (Stream<Path> walk = Files.walk(path)) {
            return walk.anyMatch(p -> p.getFileName().toString().endsWith(TscriptLibraries.EXTENSION));
        }
    }

    /** Files and folders whose name starts with a dot (.git, .DS_Store) are no part of a package. */
    private static boolean hidden(Path relative) {
        for (Path part : relative) {
            if (part.toString().startsWith(".")) return true;
        }
        return false;
    }

    private static String slashes(Path relative) {
        StringJoiner joiner = new StringJoiner("/");
        for (Path part : relative) joiner.add(part.toString());
        return joiner.toString();
    }
}
