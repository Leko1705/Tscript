package com.tscript.projectfile;

import com.tscript.runtime.tni.ModuleNatives;
import com.tscript.runtime.tni.NativeClass;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeModules;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The settings of a Tscript project: its project file {@value #FILE_NAME}, see {@link TomlProjectFile}.
 */
public class ProjectFile {

    /** the name of the project file */
    public static final String FILE_NAME = "tscript.toml";

    /**
     * Reads a project file.
     * @param filePath a {@value #FILE_NAME} (or another {@code .toml} file) or a directory with a
     *                 {@value #FILE_NAME}
     * @throws InvalidProjectFileException if the project file can not be read or is invalid
     */
    public static ProjectFile parse(String filePath){
        Path path = Path.of(filePath);
        if (Files.isDirectory(path)) path = path.resolve(FILE_NAME);
        return TomlProjectFile.read(path);
    }

    /**
     * Checks a {@value #FILE_NAME} as {@link #parse} reads it, without loading its natives (e.g.
     * for an editor).
     * @param file the project file
     * @param text its text, or null to read it
     * @return the project
     * @throws InvalidProjectFileException if it is invalid ({@link InvalidProjectFileException#getLine()})
     */
    public static ProjectFile check(Path file, String text) {
        return TomlProjectFile.read(file, text, false);
    }

    /**
     * The project file of a directory or of the next directory above it that has one, as
     * {@code tscript} finds it when it is run without a project file.
     * @return the {@value #FILE_NAME} or null
     */
    public static Path find(Path directory) {
        for (Path dir = directory.toAbsolutePath().normalize(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(FILE_NAME);
            if (Files.isRegularFile(candidate)) return candidate;
        }
        return null;
    }

    /**
     * Adds a package (a directory like the Tscript Development Kit): the directory is a source
     * directory (its modules are named after their path in it, {@code tdk/threading.tscript} is
     * {@code threading}), and the directories of its compiled modules are roots.
     */
    static void addPackage(ProjectFile projectFile, String dirName) throws Exception {
        if (!Files.isDirectory(Path.of(dirName))) throw new Exception("package directory " + dirName + " does not exist");
        String directory = Path.of(dirName).toAbsolutePath().normalize().toString();
        try (var paths = Files.walk(Path.of(dirName))) {
            paths.forEach(path -> {
                File file = path.toFile();
                if (file.getAbsolutePath().endsWith(".tscript")) {
                    projectFile.sourcePaths.add(directory);
                    projectFile.packageSourcePaths.add(directory);
                }
                else if (file.getAbsolutePath().endsWith(".tscriptc")) {
                    projectFile.roots.add(file.toPath().getParent().toAbsolutePath().toFile());
                }
            });
        }
    }

    /**
     * Adds a package folder, like a dependency with a {@code path} (e.g. the Tscript Development
     * Kit that an IDE provides).
     * @throws InvalidProjectFileException if the package can not be added
     */
    public void addPackage(String directory) {
        try {
            addPackage(this, directory);
        }
        catch (InvalidProjectFileException e) {
            throw e;
        }
        catch (Exception e) {
            throw new InvalidProjectFileException("package " + directory + ": " + e.getMessage(), e);
        }
    }

    final Set<String> sourcePaths = new HashSet<>();

    /** the natives of library packages by module name */
    final Map<String, ModuleNatives> moduleNatives = new HashMap<>();

    /** the library packages whose natives were added */
    private final Set<String> loadedPackages = new HashSet<>();

    /** the library packages whose files a module includes, by module name */
    private final Map<String, Set<String>> includedPackages = new HashMap<>();

    String fragmentPath;

    String inspectionPath;

    final Set<File> roots = new HashSet<>();

    String bootModule;

    boolean jitEnabled = true;

    boolean checkstyle = false;

    /** the source directories of packages (e.g. the tdk), they are not style checked */
    final Set<String> packageSourcePaths = new HashSet<>();

    /** the project's [package] of its {@value #FILE_NAME} */
    PackageInfo packageInfo;

    /** the [dependencies] of a {@value #FILE_NAME}, by name */
    final Map<String, Dependency> dependencies = new LinkedHashMap<>();

    /** the jars of {@code natives} of the project and its dependencies */
    final List<Path> nativeJars = new ArrayList<>();

    /** hints about the project file, e.g. settings of a dependency that are ignored */
    final List<String> warnings = new ArrayList<>();

    /** the project file */
    Path file;

    ProjectFile() {}

    /**
     * The [package] of a {@value #FILE_NAME}: what the project is (needed to publish it as a package).
     * @param name its name, e.g. {@code regex} (null if not set)
     * @param version e.g. {@code 1.2.0} (null if not set)
     */
    public record PackageInfo(String name, String version, String description, List<String> authors, String license) {
    }

    /**
     * A dependency of the [dependencies] of a {@value #FILE_NAME}. It has at most one source:
     * {@code path}, {@code git} or {@code url}; without one it comes from the package index.
     * @param name the name of the package, e.g. {@code regex}
     * @param version the required version ({@code regex = "1.2"}, see {@code com.tscript.pkg.VersionReq}), or null for any
     * @param path the directory of a dependency of a path ({@code mylib = { path = "../mylib" }}), or null
     * @param git the repository of a dependency of git ({@code geometry = { git = "https://...", tag = "v1.0" }}), or null
     * @param tag the tag of the git repository, or null
     * @param rev the commit of the git repository, or null
     * @param branch the branch of the git repository, or null
     * @param url the zip archive of a dependency of a url ({@code shapes = { url = "https://.../shapes.zip" }}), or null
     * @param sha256 the expected SHA-256 of the archive of {@code url}, or null
     */
    public record Dependency(String name, String version, Path path,
                             String git, String tag, String rev, String branch,
                             String url, String sha256) {

        public Dependency(String name, String version, Path path) {
            this(name, version, path, null, null, null, null, null, null);
        }

        /** Whether the dependency comes from the package index ({@code regex = "1.2"}). */
        public boolean isFromIndex() {
            return path == null && git == null && url == null;
        }
    }

    /**
     * What a {@value #FILE_NAME} says about its package, read without its dependencies (they need
     * not be installed) and without loading natives: what the package manager reads from a
     * package it installs.
     * @param file the project file
     * @param info its [package]
     * @param sources the source directories
     * @param natives the jars of {@code natives}
     * @param dependencies its [dependencies], in the order of the file
     */
    public record Manifest(Path file, PackageInfo info, List<Path> sources, List<Path> natives, Map<String, Dependency> dependencies) {
    }

    /**
     * Reads the [package] and [dependencies] of a project file, see {@link Manifest}.
     * @param file a {@value #FILE_NAME} or a directory with one
     * @throws InvalidProjectFileException if it can not be read or is invalid
     */
    public static Manifest readManifest(Path file) {
        if (Files.isDirectory(file)) file = file.resolve(FILE_NAME);
        return TomlProjectFile.readManifest(file);
    }

    /** The project file, or null for a project made in code. */
    public Path getFile() {
        return file;
    }

    /** The [package] of the {@value #FILE_NAME}, or null for a project made in code. */
    public PackageInfo getPackageInfo() {
        return packageInfo;
    }

    /** The [dependencies] of a {@value #FILE_NAME} (only the project's own, not those of its dependencies). */
    public Map<String, Dependency> getDependencies() {
        return Collections.unmodifiableMap(dependencies);
    }

    /** The jars with natives ({@code natives} of [package]) of the project and of its dependencies. */
    public List<Path> getNativeJars() {
        return Collections.unmodifiableList(nativeJars);
    }

    /** Hints about the project file (not errors), e.g. settings of a dependency that are ignored. */
    public List<String> getWarnings() {
        return Collections.unmodifiableList(warnings);
    }

    /**
     * The Java implementation of a native function declared in a module: registered for the
     * module or a package it is part of ({@link com.tscript.runtime.tni.NativeModule}), for a
     * library package whose files the module includes, or builtin.
     * @param module the module that declares the native function
     * @param name the name of the native function
     * @return the implementation or null
     */
    public NativeFunction getNative(String module, String name) {
        NativeFunction result = lookup(module, natives -> natives.getFunction(name));
        return result != null ? result : NativeModules.anyBuiltin(natives -> natives.getFunction(name));
    }

    /** Like {@link #getNative(String, String)} for a native class. */
    public NativeClass getNativeClass(String module, String name) {
        NativeClass result = lookup(module, natives -> natives.getNativeClass(name));
        return result != null ? result : NativeModules.anyBuiltin(natives -> natives.getNativeClass(name));
    }

    private <T> T lookup(String module, java.util.function.Function<ModuleNatives, T> getter) {
        T result = NativeModules.lookup(moduleNatives, module, getter);
        if (result != null) return result;
        Set<String> included = module == null ? null : includedPackages.get(module);
        if (included != null) {
            for (ModuleNatives natives : moduleNatives.values()) {
                for (String packageName : included) {
                    if (natives.module().equals(packageName) || natives.module().startsWith(packageName + ".")) {
                        result = getter.apply(natives);
                        if (result != null) return result;
                    }
                }
            }
        }
        return NativeModules.lookup(NativeModules.builtins(), module, getter);
    }

    /** The builtin native function of a module, for a program run without a project file. */
    public static NativeFunction getBuiltinNative(String module, String name) {
        NativeFunction result = NativeModules.lookup(NativeModules.builtins(), module, natives -> natives.getFunction(name));
        return result != null ? result : NativeModules.anyBuiltin(natives -> natives.getFunction(name));
    }

    /** The builtin native class of a module, for a program run without a project file. */
    public static NativeClass getBuiltinNativeClass(String module, String name) {
        NativeClass result = NativeModules.lookup(NativeModules.builtins(), module, natives -> natives.getNativeClass(name));
        return result != null ? result : NativeModules.anyBuiltin(natives -> natives.getNativeClass(name));
    }

    /**
     * Adds the natives of a package of a library root (once per package).
     * @param packageName the top-level package, e.g. {@code regex}
     * @param jars its jars
     * @throws IllegalStateException if the natives can not be loaded
     */
    public void addLibraryPackage(String packageName, List<Path> jars) {
        if (!loadedPackages.add(packageName)) return;
        NativeModules.loadPackage(packageName, jars, moduleNatives);
    }

    /**
     * Adds natives to the project, as a jar of {@code natives} does with its {@link NativeModule}
     * services (e.g. natives that a program embedding Tscript provides).
     * @throws IllegalStateException if a native is registered twice
     */
    public void addNatives(NativeModule natives) {
        NativeModules.register(moduleNatives, natives);
    }

    /**
     * The module includes files of a library package: the natives declared in them are part of
     * the module, their implementations are the ones of the package.
     */
    public void addIncludedPackage(String module, String packageName) {
        includedPackages.computeIfAbsent(module, m -> new LinkedHashSet<>()).add(packageName);
    }

    /** Adds a directory with compiled modules. */
    public void addRoot(File root) {
        roots.add(root);
    }

    public File[] getRoots() {
        return roots.toArray(new File[0]);
    }

    public String getBootModule() {
        return bootModule;
    }

    public Set<String> getSourcePaths() {
        return sourcePaths;
    }

    public String getFragmentPath() {
        return fragmentPath;
    }

    public String getInspectionPath() {
        return inspectionPath;
    }

    public boolean isJitEnabled() {
        return jitEnabled;
    }

    /** Whether the coding style of the sources is checked ({@code checkstyle = true}), as the reference implementation can. */
    public boolean isCheckstyleEnabled() {
        return checkstyle;
    }

    /** Whether the source directory belongs to a package (and not to the project itself). */
    public boolean isPackageSourcePath(String path) {
        return packageSourcePaths.contains(path) || packageSourcePaths.contains(Path.of(path).toAbsolutePath().toString());
    }
}
