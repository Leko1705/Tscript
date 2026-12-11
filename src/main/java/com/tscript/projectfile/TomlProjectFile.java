package com.tscript.projectfile;

import com.tscript.library.TscriptLibraries;
import com.tscript.runtime.tni.NativeModules;
import org.tomlj.Toml;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseError;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlPosition;
import org.tomlj.TomlTable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.*;

/**
 * Reads a project file {@code tscript.toml}:
 * <pre>
 * [package]                  what the project is; also read from the project's dependencies
 * name = "tetris"
 * version = "0.1.0"
 * description = "..."
 * authors = ["..."]
 * license = "MIT"
 * src = "src"                the source directories (a string or an array; default "src")
 * natives = ["libs/x.jar"]   jars with the natives of the project (NativeModule services)
 *
 * [dependencies]             also read from the project's dependencies (transitive)
 * regex = "1.2"              an installed package (TSCRIPT_HOME/packages, TSCRIPT_PATH, the builtins)
 * mylib = { path = "../mylib" }   a project in a directory (with a tscript.toml, or a package folder)
 *
 * [run]                      only of the project that is run
 * main = "tetris"            the module to run
 * jit = true                 (default true)
 *
 * [build]                    only of the project that is run
 * out = "out"                the compiled modules (default "out")
 * inspection = "out/inspect" readable bytecode (optional)
 * checkstyle = false         style checks of the project's own sources (default false)
 * roots = ["more"]           further directories with compiled modules (optional)
 * </pre>
 * Paths are relative to the directory of the project file. Unknown tables and keys are errors,
 * so that a misspelled setting is not ignored.
 */
final class TomlProjectFile {

    static final String PACKAGE = "package";
    static final String DEPENDENCIES = "dependencies";
    static final String RUN = "run";
    static final String BUILD = "build";

    /** the keys of each table (the keys of [dependencies] are package names) */
    static final Map<String, List<String>> KEYS = Map.of(
            PACKAGE, List.of("name", "version", "description", "authors", "license", "src", "natives"),
            RUN, List.of("main", "jit"),
            BUILD, List.of("out", "inspection", "checkstyle", "roots"));

    static final String DEFAULT_SOURCES = "src";
    static final String DEFAULT_OUTPUT = "out";

    private TomlProjectFile() {
    }

    static ProjectFile read(Path file) {
        return read(file, null, true);
    }

    /**
     * @param text the text of the file (e.g. of an editor), or null to read it
     * @param loadNatives whether the jars of {@code natives} are loaded (else only checked)
     */
    static ProjectFile read(Path file, String text, boolean loadNatives) {
        ProjectFile project = new ProjectFile();
        Set<Path> read = new HashSet<>();
        read.add(file.toAbsolutePath().normalize());
        new Reader(project, read, TscriptLibraries.fromEnvironment(), loadNatives).readProject(file, text, null);
        return project;
    }

    /** One reading: the project and all its dependencies of paths. */
    private record Reader(ProjectFile project, Set<Path> read, TscriptLibraries libraries, boolean loadNatives) {

        /**
         * @param dependency the name of the dependency the file is read for, null for the project
         */
        void readProject(Path file, String text, String dependency) {
            Path toml = file.toAbsolutePath().normalize();
            TomlParseResult result;
            try {
                result = text != null ? Toml.parse(text) : Toml.parse(toml);
            }
            catch (NoSuchFileException e) {
                throw new InvalidProjectFileException("can not find file " + toml, e);
            }
            catch (IOException e) {
                throw new InvalidProjectFileException("can not read " + toml + ": " + e.getMessage(), e);
            }
            if (result.hasErrors()) {
                TomlParseError error = result.errors().get(0);
                throw new InvalidProjectFileException(toml + " (line " + error.position().line() + "): " + message(error), error,
                        toml, error.position().line());
            }

            File source = toml.toFile();
            Path directory = toml.getParent();
            Section section = new Section(toml, result);
            section.checkTables();

            TomlTable packageTable = section.table(PACKAGE);
            ProjectFile.PackageInfo info = packageInfo(section, packageTable);
            if (dependency == null) {
                project.file = toml;
                project.packageInfo = info;
            }
            else if (info.name() != null && !info.name().equals(dependency)) {
                throw section.error(List.of(PACKAGE, "name"), "the dependency '" + dependency + "' is the package '" + info.name() + "'");
            }

            // the sources and natives of the package
            for (String path : section.paths(packageTable, PACKAGE, "src", List.of(DEFAULT_SOURCES))) {
                Path sources = directory.resolve(path).normalize();
                if (!Files.isDirectory(sources)) {
                    throw section.error(packageTable != null && packageTable.contains("src") ? List.of(PACKAGE, "src") : List.of(),
                            "the source directory " + sources + " does not exist" + (packageTable != null && packageTable.contains("src") ? "" : " (set 'src' in [package])"));
                }
                project.sourcePaths.add(sources.toString());
                if (dependency != null) project.packageSourcePaths.add(sources.toString());
            }
            List<Path> jars = new ArrayList<>();
            for (String path : section.paths(packageTable, PACKAGE, "natives", List.of())) {
                Path jar = directory.resolve(path).normalize();
                if (!Files.isRegularFile(jar)) throw section.error(List.of(PACKAGE, "natives"), "the jar " + jar + " does not exist");
                jars.add(jar);
                project.nativeJars.add(jar);
            }
            if (!jars.isEmpty() && loadNatives) {
                String name = info.name() != null ? info.name() : dependency != null ? dependency : directory.getFileName().toString();
                try {
                    NativeModules.loadPackage(name, null, jars, project.moduleNatives);
                }
                catch (IllegalStateException e) {
                    throw section.error(List.of(PACKAGE, "natives"), e.getMessage());
                }
            }

            // the settings of the project that is run
            TomlTable run = section.table(RUN);
            TomlTable build = section.table(BUILD);
            if (dependency == null) {
                if (run != null) {
                    project.bootModule = section.string(run, RUN, "main");
                    Boolean jit = section.bool(run, RUN, "jit");
                    if (jit != null) project.jitEnabled = jit;
                }
                String out = build == null ? null : section.string(build, BUILD, "out");
                project.fragmentPath = directory.resolve(out != null ? out : DEFAULT_OUTPUT).normalize().toString();
                project.roots.add(new File(project.fragmentPath));
                if (build != null) {
                    String inspection = section.string(build, BUILD, "inspection");
                    if (inspection != null) project.inspectionPath = directory.resolve(inspection).normalize().toString();
                    Boolean checkstyle = section.bool(build, BUILD, "checkstyle");
                    if (checkstyle != null) project.checkstyle = checkstyle;
                    for (String root : section.paths(build, BUILD, "roots", List.of())) {
                        project.roots.add(directory.resolve(root).normalize().toFile());
                    }
                }
            }
            else {
                List<String> ignored = new ArrayList<>();
                if (run != null) ignored.add("[" + RUN + "]");
                if (build != null) ignored.add("[" + BUILD + "]");
                if (!ignored.isEmpty()) {
                    project.warnings.add("the dependency '" + dependency + "' (" + toml + "): " + String.join(" and ", ignored)
                            + (ignored.size() == 1 ? " is" : " are") + " ignored, only the settings of the project that is run apply");
                }
            }

            // the dependencies
            TomlTable dependencies = section.table(DEPENDENCIES);
            if (dependencies == null) return;
            for (String name : dependencies.keySet()) {
                    List<String> key = List.of(DEPENDENCIES, name);
                    if (!TscriptLibraries.isIdentifier(name)) throw section.error(key, "'" + name + "' is no valid package name");
                    ProjectFile.Dependency spec = dependency(section, directory, name, dependencies.get(List.of(name)));
                    if (dependency == null) project.dependencies.put(name, spec);
                    if (spec.path() != null) {
                        addPathDependency(section, key, spec, source);
                    }
                    else if (libraries.findModule(name) == null) {
                        throw section.error(key, "the dependency '" + name + "' is not installed: there is no module or package '"
                                + name + "' in " + describeRoots());
                    }
            }
        }

        private void addPathDependency(Section section, List<String> key, ProjectFile.Dependency spec, File source) {
            Path directory = spec.path();
            if (!Files.isDirectory(directory)) throw section.error(key, "the directory " + directory + " of the dependency '" + spec.name() + "' does not exist");
            Path toml = directory.resolve(ProjectFile.FILE_NAME);
            if (Files.isRegularFile(toml)) {
                if (!read.add(toml.toAbsolutePath().normalize())) return;
                readProject(toml, null, spec.name());
                return;
            }
            // a package folder without a project file, like a 'package' line of the former format
            if (!read.add(directory.toAbsolutePath().normalize())) return;
            try {
                project.loaded.add(source);
                ProjectFile.addPackage(project, directory.toString(), project.loaded);
            }
            catch (InvalidProjectFileException e) {
                throw e;
            }
            catch (Exception e) {
                throw section.error(key, "the dependency '" + spec.name() + "': " + e.getMessage());
            }
        }

        private String describeRoots() {
            List<Path> roots = libraries.roots();
            return roots.isEmpty() ? "the builtin modules" : String.join(", ", roots.stream().map(Path::toString).toList());
        }
    }

    private static ProjectFile.Dependency dependency(Section section, Path directory, String name, Object value) {
        List<String> key = List.of(DEPENDENCIES, name);
        if (value instanceof String version) {
            if (version.isBlank()) throw section.error(key, "the version of '" + name + "' is empty (\"*\" for any)");
            return new ProjectFile.Dependency(name, version, null);
        }
        if (value instanceof TomlTable table) {
            for (String k : table.keySet()) {
                if (!k.equals("path") && !k.equals("version")) {
                    throw section.error(key, "unknown key '" + k + "' of the dependency '" + name + "' (known: path, version)");
                }
            }
            Object path = table.get(List.of("path"));
            Object version = table.get(List.of("version"));
            if (path != null && !(path instanceof String)) throw section.error(key, "'path' of '" + name + "' must be a string");
            if (version != null && !(version instanceof String)) throw section.error(key, "'version' of '" + name + "' must be a string");
            if (path == null && version == null) throw section.error(key, "the dependency '" + name + "' needs a 'path' or a 'version'");
            return new ProjectFile.Dependency(name, (String) version, path == null ? null : directory.resolve((String) path).normalize());
        }
        throw section.error(key, "the dependency '" + name + "' must be a version (\"1.2\") or a table ({ path = \"../" + name + "\" })");
    }

    private static ProjectFile.PackageInfo packageInfo(Section section, TomlTable table) {
        if (table == null) return new ProjectFile.PackageInfo(null, null, null, List.of(), null);
        String name = section.string(table, PACKAGE, "name");
        if (name != null && !TscriptLibraries.isIdentifier(name)) {
            throw section.error(List.of(PACKAGE, "name"), "'" + name + "' is no valid package name (letters, digits and _, not starting with a digit)");
        }
        return new ProjectFile.PackageInfo(name,
                section.string(table, PACKAGE, "version"),
                section.string(table, PACKAGE, "description"),
                section.paths(table, PACKAGE, "authors", List.of()),
                section.string(table, PACKAGE, "license"));
    }

    private static String message(TomlParseError error) {
        String message = error.getMessage();
        // tomlj appends the position, which is part of the message already
        int at = message.lastIndexOf(" (line ");
        return at > 0 ? message.substring(0, at) : message;
    }

    /** Typed access to the tables of a project file, with errors that name the file and the line. */
    private record Section(Path file, TomlParseResult toml) {

        void checkTables() {
            for (String table : toml.keySet()) {
                if (!table.equals(DEPENDENCIES) && !KEYS.containsKey(table)) {
                    throw error(List.of(table), "unknown " + (toml.get(List.of(table)) instanceof TomlTable ? "table [" + table + "]" : "key '" + table + "'")
                            + " (known: [package], [dependencies], [run], [build])");
                }
                if (!(toml.get(List.of(table)) instanceof TomlTable t)) {
                    throw error(List.of(table), "'" + table + "' must be a table: [" + table + "]");
                }
                List<String> keys = KEYS.get(table);
                if (keys == null) continue;
                for (String key : t.keySet()) {
                    if (!keys.contains(key)) {
                        throw error(List.of(table, key), "unknown key '" + key + "' in [" + table + "] (known: " + String.join(", ", keys) + ")");
                    }
                }
            }
        }

        TomlTable table(String name) {
            return toml.get(List.of(name)) instanceof TomlTable table ? table : null;
        }

        String string(TomlTable table, String tableName, String key) {
            Object value = table.get(List.of(key));
            if (value == null) return null;
            if (!(value instanceof String s)) throw error(List.of(tableName, key), "'" + key + "' must be a string");
            return s;
        }

        Boolean bool(TomlTable table, String tableName, String key) {
            Object value = table.get(List.of(key));
            if (value == null) return null;
            if (!(value instanceof Boolean b)) throw error(List.of(tableName, key), "'" + key + "' must be true or false");
            return b;
        }

        /** A string or an array of strings. */
        List<String> paths(TomlTable table, String tableName, String key, List<String> defaults) {
            Object value = table == null ? null : table.get(List.of(key));
            if (value == null) return defaults;
            if (value instanceof String s) return List.of(s);
            if (value instanceof TomlArray array) {
                List<String> result = new ArrayList<>();
                for (Object element : array.toList()) {
                    if (!(element instanceof String s)) throw error(List.of(tableName, key), "'" + key + "' must be a string or an array of strings");
                    result.add(s);
                }
                return result;
            }
            throw error(List.of(tableName, key), "'" + key + "' must be a string or an array of strings");
        }

        InvalidProjectFileException error(List<String> key, String message) {
            TomlPosition position = key.isEmpty() ? null : toml.inputPositionOf(key);
            String where = position != null ? file + " (line " + position.line() + ")" : file.toString();
            return new InvalidProjectFileException(where + ": " + message, null, file, position != null ? position.line() : -1);
        }
    }
}
