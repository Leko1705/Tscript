package com.tscript.library;

import com.tscript.compiler.impl.parse.TscriptTokenType;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The library roots: directories with modules and packages that every project can import or
 * include, like the standard library and the {@code site-packages} of Python. In search order:
 * <ol>
 *     <li>{@code $TSCRIPT_HOME/lib}: the builtin modules, shipped with Tscript (e.g. {@code threading})</li>
 *     <li>{@code $TSCRIPT_HOME/packages}: installed packages</li>
 *     <li>{@code $TSCRIPT_PATH}: optional further directories (e.g. packages under development),
 *     separated by {@link File#pathSeparator} ({@code :} or {@code ;} on Windows)</li>
 *     <li>the tdk bundled with the runtime ({@link BundledTdk}): the builtins of a runtime that
 *     is not installed (or newer than the installation)</li>
 * </ol>
 * {@code TSCRIPT_HOME} defaults to {@code ~/.tscript}. The system properties {@code tscript.home}
 * and {@code tscript.path} take precedence over the environment variables (an empty value
 * switches the setting off). Roots that do not exist are ignored.
 * <p>
 * In every root, a module is found by its name:
 * <pre>
 * colors.tscript             module colors          (natives: colors.jar next to it)
 * regex/__init__.tscript     module regex           (the package regex)
 * regex/foo.tscript          module regex.foo
 * regex/re/__init__.tscript  module regex.re
 * regex/re/bar.tscript       module regex.re.bar
 * regex/bin/regex.jar        natives of the package regex (any *.jar in the package folder)
 * </pre>
 * The first root that has the module wins; a root that has both {@code a/b.tscript} and
 * {@code a/b/__init__.tscript} is an error.
 */
public final class TscriptLibraries {

    public static final String HOME_VARIABLE = "TSCRIPT_HOME";
    public static final String PATH_VARIABLE = "TSCRIPT_PATH";
    public static final String HOME_PROPERTY = "tscript.home";
    public static final String PATH_PROPERTY = "tscript.path";

    /** the folder of the builtin modules in {@code TSCRIPT_HOME} */
    public static final String BUILTINS_FOLDER = "lib";
    /** the folder of the installed packages in {@code TSCRIPT_HOME} */
    public static final String PACKAGES_FOLDER = "packages";
    /**
     * the folder in {@code TSCRIPT_HOME/packages} with the metadata of the installed packages, of
     * the package manager: {@code .installed/<package>/tscript.toml} (the package's project file)
     * and {@code files.txt} (the installed files). It is no module: its name is no identifier.
     */
    public static final String INSTALLED_FOLDER = ".installed";
    /**
     * the folder of a project with its own packages ({@code <project>/.tscript/packages}), installed
     * by {@code tscript install}; it is no source directory, the project's .gitignore leaves it out
     */
    public static final String PROJECT_FOLDER = ".tscript";
    /** the project file (as {@code ProjectFile.FILE_NAME}) */
    static final String PROJECT_FILE = "tscript.toml";
    /** the folder of the downloads of the package manager in {@code TSCRIPT_HOME} */
    public static final String CACHE_FOLDER = "cache";
    /** the default of {@code TSCRIPT_HOME}, in the user's home directory */
    public static final String DEFAULT_HOME = ".tscript";

    public static final String EXTENSION = ".tscript";
    /** the name of the file of a package's own module ({@code regex/__init__.tscript} is module {@code regex}) */
    public static final String INIT = "__init__";

    /**
     * A module of a library root.
     * @param name its name, e.g. {@code regex.foo}
     * @param source its source file
     * @param root the library root it was found in
     * @param packageName the top-level package (or single-file module) it belongs to, e.g. {@code regex}:
     *                    its natives are shared by all modules of the package
     * @param nativeJars the jars with the natives of the package, in a stable order
     */
    public record LibraryModule(String name, Path source, Path root, String packageName, List<Path> nativeJars) {
    }

    private final List<Path> roots;

    public TscriptLibraries(List<Path> roots) {
        Set<Path> result = new LinkedHashSet<>();
        for (Path root : roots) {
            if (root == null) continue;
            Path normalized = root.toAbsolutePath().normalize();
            if (Files.isDirectory(normalized)) result.add(normalized);
        }
        this.roots = List.copyOf(result);
    }

    /** The roots of {@code TSCRIPT_HOME} and {@code TSCRIPT_PATH} (or of their system properties) and the bundled tdk. */
    public static TscriptLibraries fromEnvironment() {
        return fromEnvironment(true);
    }

    /**
     * @param withBundledTdk whether the tdk bundled with the runtime is the last root
     * @return the roots of {@code TSCRIPT_HOME} and {@code TSCRIPT_PATH} (or of their system properties)
     */
    public static TscriptLibraries fromEnvironment(boolean withBundledTdk) {
        return forProject(null, withBundledTdk);
    }

    /**
     * The roots of a project: after the builtins its own packages ({@code <project>/.tscript/packages},
     * installed by {@code tscript install}), then the roots of {@link #fromEnvironment()}.
     * @param projectDirectory the directory of the project's {@code tscript.toml}, or null for none
     */
    public static TscriptLibraries forProject(Path projectDirectory) {
        return forProject(projectDirectory, true);
    }

    /**
     * @param projectDirectory the directory of the project's {@code tscript.toml}, or null for none
     * @param withBundledTdk whether the tdk bundled with the runtime is the last root
     */
    public static TscriptLibraries forProject(Path projectDirectory, boolean withBundledTdk) {
        List<Path> roots = new ArrayList<>();
        Path home = home();
        if (home != null) roots.add(home.resolve(BUILTINS_FOLDER));
        if (projectDirectory != null) roots.add(projectPackages(projectDirectory));
        if (home != null) roots.add(home.resolve(PACKAGES_FOLDER));
        String path = setting(PATH_PROPERTY, PATH_VARIABLE);
        if (path != null) {
            for (String entry : path.split(File.pathSeparator)) {
                if (!entry.isBlank()) roots.add(Path.of(entry.strip()));
            }
        }
        if (withBundledTdk) roots.add(BundledTdk.extracted());
        return new TscriptLibraries(roots);
    }

    /**
     * The roots for a source file: those of the project it belongs to (the next directory above it
     * with a {@code tscript.toml}), else those of {@link #fromEnvironment()}.
     */
    public static TscriptLibraries forSource(Path sourceFile) {
        if (sourceFile == null) return fromEnvironment();
        for (Path dir = sourceFile.toAbsolutePath().normalize().getParent(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve(PROJECT_FILE))) return forProject(dir);
        }
        return fromEnvironment();
    }

    /** The folder of a project's own packages: {@code <project>/.tscript/packages}. */
    public static Path projectPackages(Path projectDirectory) {
        return projectDirectory.resolve(PROJECT_FOLDER).resolve(PACKAGES_FOLDER);
    }

    /**
     * {@code TSCRIPT_HOME}: the setting, else {@code ~/.tscript}.
     * @return the directory (it need not exist) or null if it is switched off
     */
    public static Path home() {
        String home = setting(HOME_PROPERTY, HOME_VARIABLE);
        if (home == null) {
            String user = System.getProperty("user.home");
            return user == null || user.isBlank() ? null : Path.of(user, DEFAULT_HOME);
        }
        return home.isBlank() ? null : Path.of(home.strip());
    }

    private static String setting(String property, String variable) {
        String value = System.getProperty(property);
        return value != null ? value : System.getenv(variable);
    }

    /** The existing roots in search order: {@code TSCRIPT_HOME/lib}, {@code TSCRIPT_HOME/packages}, then {@code TSCRIPT_PATH}. */
    public List<Path> roots() {
        return roots;
    }

    public boolean isEmpty() {
        return roots.isEmpty();
    }

    /**
     * A package (or single-file module) that can be imported from a library root, e.g. for a
     * dependency of a {@code tscript.toml}.
     * @param name its name, e.g. {@code regex}
     * @param root the library root
     * @param version the version of {@code packages/.installed/<name>/tscript.toml}, or null
     */
    public record AvailablePackage(String name, Path root, String version) {
    }

    /** The packages and single-file modules of all roots, by name (the first root of a name wins). */
    public java.util.Map<String, AvailablePackage> availablePackages() {
        java.util.Map<String, AvailablePackage> result = new java.util.TreeMap<>();
        for (Path root : roots) {
            java.util.List<Path> children;
            try (var stream = Files.list(root)) {
                children = stream.sorted().toList();
            }
            catch (java.io.IOException e) {
                continue;
            }
            for (Path child : children) {
                String fileName = child.getFileName().toString();
                String name = Files.isDirectory(child) ? fileName
                        : fileName.endsWith(EXTENSION) ? fileName.substring(0, fileName.length() - EXTENSION.length()) : null;
                if (name == null || !isIdentifier(name) || name.equals(INIT) || result.containsKey(name)) continue;
                if (Files.isDirectory(child) && !containsSources(child)) continue;
                result.put(name, new AvailablePackage(name, root, installedVersion(root, name)));
            }
        }
        return result;
    }

    private static boolean containsSources(Path directory) {
        try (var files = Files.walk(directory)) {
            return files.anyMatch(file -> file.getFileName().toString().endsWith(EXTENSION));
        }
        catch (java.io.IOException | java.io.UncheckedIOException e) {
            return false;
        }
    }

    /** The version of an installed package of the package manager ({@code .installed/<name>/tscript.toml}), or null. */
    public static String installedVersion(Path root, String name) {
        Path metadata = root.resolve(INSTALLED_FOLDER).resolve(name).resolve("tscript.toml");
        if (!Files.isRegularFile(metadata)) return null;
        try {
            Object version = org.tomlj.Toml.parse(metadata).get(java.util.List.of("package", "version"));
            return version instanceof String v ? v : null;
        }
        catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * Finds the module with the given name.
     * @param name a dotted name like {@code regex.foo}
     * @return the module or null if no root has it (or the name can not name a module)
     * @throws LibraryException if a root has the module twice ({@code a/b.tscript} and {@code a/b/__init__.tscript})
     */
    public LibraryModule findModule(String name) {
        String[] segments = name.split("[.]", -1);
        for (String segment : segments) {
            if (!isIdentifier(segment) || segment.equals(INIT)) return null;
        }
        String relative = String.join("/", segments);
        for (Path root : roots) {
            Path file = find(root, relative);
            if (file != null) return new LibraryModule(name, file, root, segments[0], nativeJars(root, segments[0]));
        }
        return null;
    }

    /**
     * Finds the file of an {@code include "path";} directive: {@code path}, {@code path.tscript}
     * or {@code path/__init__.tscript} in the first root that has one.
     * @param path a path with '/' as separator, the extension {@code .tscript} is optional
     * @return the file or null
     * @throws LibraryException if a root has both {@code path.tscript} and {@code path/__init__.tscript}
     */
    public Path findInclude(String path) {
        if (path.isEmpty() || Path.of(path).isAbsolute()) return null;
        String relative = path.endsWith(EXTENSION) ? path.substring(0, path.length() - EXTENSION.length()) : path;
        for (Path root : roots) {
            Path resolved = root.resolve(path).normalize();
            if (!resolved.startsWith(root)) continue; // no '..' out of the root
            if (Files.isRegularFile(resolved)) return resolved;
            Path file = find(root, relative);
            if (file != null) return file;
        }
        return null;
    }

    /** {@code root/relative.tscript} or {@code root/relative/__init__.tscript}. */
    private static Path find(Path root, String relative) {
        Path module = root.resolve(relative + EXTENSION).normalize();
        Path init = root.resolve(relative).resolve(INIT + EXTENSION).normalize();
        if (!module.startsWith(root)) return null;
        boolean isModule = Files.isRegularFile(module), isPackage = Files.isRegularFile(init);
        if (isModule && isPackage) {
            throw new LibraryException("'" + relative.replace('/', '.') + "' is ambiguous: both "
                    + module + " and " + init + " exist; remove or rename one of them");
        }
        return isModule ? module : isPackage ? init : null;
    }

    /**
     * The module a source file of a library root is, e.g. {@code <root>/regex/re/bar.tscript}
     * is module {@code regex.re.bar}.
     * @return the module or null if the file is in no root or its path names no module
     */
    public LibraryModule moduleOf(Path sourceFile) {
        Path file = sourceFile.toAbsolutePath().normalize();
        for (Path root : roots) {
            if (!file.startsWith(root) || file.equals(root)) continue;
            String name = moduleName(root.relativize(file));
            if (name == null) return null;
            return new LibraryModule(name, file, root, name.split("[.]")[0], nativeJars(root, name.split("[.]")[0]));
        }
        return null;
    }

    /**
     * The name of the module of a source file in a source root: its path in the root, e.g.
     * {@code <root>/games/tetris.tscript} is {@code games.tetris} and
     * {@code <root>/games/__init__.tscript} is {@code games}. This is the rule for library roots
     * and for the source directories of projects.
     * @return the name, or null if the file is not in the root or its path names no module
     *         (a part is no identifier, or it is {@code <root>/__init__.tscript})
     */
    public static String moduleNameOf(Path root, Path sourceFile) {
        Path base = root.toAbsolutePath().normalize();
        Path file = sourceFile.toAbsolutePath().normalize();
        if (!file.startsWith(base) || file.equals(base)) return null;
        return moduleName(base.relativize(file));
    }

    /** The name of the module of a file relative to a root, or null. */
    private static String moduleName(Path relative) {
        String fileName = relative.getFileName().toString();
        if (!fileName.endsWith(EXTENSION)) return null;
        List<String> segments = new ArrayList<>();
        for (int i = 0; i < relative.getNameCount() - 1; i++) segments.add(relative.getName(i).toString());
        String last = fileName.substring(0, fileName.length() - EXTENSION.length());
        if (!last.equals(INIT)) segments.add(last);
        if (segments.isEmpty()) return null; // <root>/__init__.tscript
        for (String segment : segments) {
            if (!isIdentifier(segment) || segment.equals(INIT)) return null;
        }
        return String.join(".", segments);
    }

    /**
     * The jars with the natives of a top-level package or single-file module: every jar in the
     * folder {@code root/name} (in any sub folder), or {@code root/name.jar}.
     */
    public static List<Path> nativeJars(Path root, String packageName) {
        Path folder = root.resolve(packageName);
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.walk(folder)) {
                return files.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".jar"))
                        .sorted()
                        .toList();
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        Path jar = root.resolve(packageName + ".jar");
        return Files.isRegularFile(jar) ? List.of(jar) : List.of();
    }

    /** Whether the text is an identifier: letters, digits and '_', not starting with a digit, no keyword. */
    public static boolean isIdentifier(String name) {
        if (name == null || name.isEmpty()) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isLetter(c) && c != '_' && (i == 0 || !Character.isDigit(c))) return false;
        }
        return TscriptTokenType.fromLexeme(name) == TscriptTokenType.IDENTIFIER;
    }
}
