package com.tscript.projectfile;

import com.tscript.runtime.tni.ModuleNatives;
import com.tscript.runtime.tni.NativeClass;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.NativeModules;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.*;

/**
 * The settings of a Tscript project: its project file {@value #FILE_NAME} (see
 * {@link TomlProjectFile}), or a project file of the former format ({@code .tsrt}: lines like
 * {@code src src}, {@code run main}).
 */
public class ProjectFile {

    /** the name of the project file */
    public static final String FILE_NAME = "tscript.toml";

    /** the extension of project files of the former format */
    public static final String LEGACY_EXTENSION = ".tsrt";

    /**
     * Reads a project file.
     * @param filePath a {@value #FILE_NAME} (or another {@code .toml} file), a directory with a
     *                 {@value #FILE_NAME}, or a project file of the former format ({@code .tsrt})
     * @throws InvalidProjectFileException if the project file can not be read or is invalid
     */
    public static ProjectFile parse(String filePath){
        Path path = Path.of(filePath);
        if (Files.isDirectory(path)) path = path.resolve(FILE_NAME);
        if (path.getFileName() != null && path.getFileName().toString().endsWith(".toml")) {
            return TomlProjectFile.read(path);
        }
        return parse(filePath, new HashSet<>());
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

    /** Whether the file is a project file of the former format ({@code .tsrt}). */
    public static boolean isLegacy(Path file) {
        return file.getFileName() != null && file.getFileName().toString().endsWith(LEGACY_EXTENSION);
    }

    private static ProjectFile parse(String fileName, Set<File> loaded) {
        int lineNum = 0;
        try {
            ProjectFile projectFile = new ProjectFile();
            projectFile.loaded = loaded;
            projectFile.file = Path.of(fileName).toAbsolutePath();

            List<String> lines = Files.readAllLines(Path.of(fileName));

            for (String line : lines) {
                lineNum++;
                String[] split = line.split(" ");

                switch (split[0]) {
                    case "native" -> {
                        if (split.length != 2) throw new Exception();
                        String included = split[1];
                        Class<?> clazz = Class.forName(included);
                        if (NativeClass.class.isAssignableFrom(clazz)) {
                            NativeClass nativeClass = (NativeClass) clazz.getConstructor().newInstance();
                            if (projectFile.nativeClasses.containsKey(nativeClass.getName())) {
                                throw new Exception("native class '" + nativeClass.getName() + "' already loaded");
                            }
                            projectFile.nativeClasses.put(nativeClass.getName(), nativeClass);
                            continue;
                        }
                        if (!NativeFunction.class.isAssignableFrom(clazz)) {
                            throw new Exception("included class " + included + " is neither a native function nor a native class");
                        }
                        NativeFunction nativeFunction = (NativeFunction) clazz.getConstructor().newInstance();
                        if (projectFile.natives.containsKey(nativeFunction.getName())) {
                            throw new Exception("native function '" + nativeFunction.getName() + "' already loaded");
                        }
                        projectFile.natives.put(nativeFunction.getName(), nativeFunction);
                    }
                    case "package" -> {
                        if (split.length != 2) throw new Exception("missing dependency path");
                        addPackage(projectFile, split[1], loaded);
                    }
                    case "src" -> {
                        if (split.length != 2) throw new Exception();
                        if (projectFile.sourcePaths.contains(split[1])) throw new Exception("source path already set");
                        projectFile.sourcePaths.add(split[1]);
                    }
                    case "out" -> {
                        if (split.length != 2) throw new Exception();
                        if (projectFile.fragmentPath != null) throw new Exception("output path already set");
                        projectFile.fragmentPath = split[1];
                    }
                    case "inspection" -> {
                        if (split.length != 2) throw new Exception();
                        if (projectFile.inspectionPath != null) throw new Exception("inspection path already set");
                        projectFile.inspectionPath = split[1];
                    }
                    case "run" -> {
                        if (split.length != 2) throw new Exception();
                        if (projectFile.bootModule != null) throw new Exception("boot module already set");
                        projectFile.bootModule = split[1];
                    }
                    case "root" -> {
                        if (split.length != 2) throw new Exception();
                        File root = new File(split[1]);
                        projectFile.roots.add(root);
                    }
                    case "checkstyle" -> {
                        if (split.length != 2 || !(split[1].equalsIgnoreCase("on") || split[1].equalsIgnoreCase("off")))
                            throw new Exception("'on' or 'off' expected for flag 'checkstyle'");
                        projectFile.checkstyle = split[1].equalsIgnoreCase("on");
                    }
                    case "jit" -> {
                        try {
                            if (split.length != 2) throw new Exception();
                            if (split[1].equalsIgnoreCase("on")){
                                projectFile.jitEnabled = true;
                            }
                            else if (split[1].equalsIgnoreCase("off")){
                                projectFile.jitEnabled = false;
                            }
                           else {
                               throw new NumberFormatException();
                            }
                        }
                        catch (NumberFormatException e){
                            throw new Exception("'on' or 'off' expected for flag 'jit'");
                        }
                    }
                }

            }

            if (projectFile.fragmentPath != null) {
                projectFile.roots.add(new File(projectFile.fragmentPath));
            }

            return projectFile;
        }
        catch (NoSuchFileException e){
            throw new InvalidProjectFileException("can not find file " + fileName, e);
        }
        catch (InvalidProjectFileException e) {
            throw e;
        }
        catch (Exception e) {
            throw new InvalidProjectFileException("In line " + lineNum + ": " + e.getMessage(), e);
        }
    }

    /**
     * Adds a package (a directory like the Tscript Development Kit): its project files (natives),
     * the directories of its sources and of its compiled modules.
     */
    static void addPackage(ProjectFile projectFile, String dirName, Set<File> loaded) throws Exception {
        if (!Files.isDirectory(Path.of(dirName))) throw new Exception("package directory " + dirName + " does not exist");
        try (var paths = Files.walk(Path.of(dirName))) {
            paths.forEach(path -> {
                File file = path.toFile();
                if (file.getAbsolutePath().endsWith(".tsrt")) {
                    if (loaded.contains(file)) return;
                    loaded.add(file);
                    ProjectFile bf = ProjectFile.parse(file.getAbsolutePath(), loaded);
                    try {
                        bind(bf, projectFile);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }
                else if (file.getAbsolutePath().endsWith(".tscript")) {
                    String directory = file.toPath().getParent().toAbsolutePath().toString();
                    projectFile.sourcePaths.add(directory);
                    projectFile.packageSourcePaths.add(directory);
                }
                else if (file.getAbsolutePath().endsWith(".tscriptc")) {
                    projectFile.roots.add(file.toPath().getParent().toAbsolutePath().toFile());
                }
            });
        }
        catch (RuntimeException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    /**
     * Adds a package as a {@code package} line of the project file does (e.g. the Tscript
     * Development Kit that an IDE provides).
     * @throws InvalidProjectFileException if the package can not be added
     */
    public void addPackage(String directory) {
        try {
            addPackage(this, directory, loaded);
        }
        catch (InvalidProjectFileException e) {
            throw e;
        }
        catch (Exception e) {
            throw new InvalidProjectFileException("package " + directory + ": " + e.getMessage(), e);
        }
    }

    private static void bind(ProjectFile merged, ProjectFile actual) throws Exception {
        for (Map.Entry<String, NativeFunction> entry : merged.natives.entrySet()) {
            if (actual.natives.containsKey(entry.getKey())){
                throw new Exception("native function '" + entry.getKey() + "' already loaded");
            }
            actual.natives.put(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, NativeClass> entry : merged.nativeClasses.entrySet()) {
            if (actual.nativeClasses.containsKey(entry.getKey())){
                throw new Exception("native class '" + entry.getKey() + "' already loaded");
            }
            actual.nativeClasses.put(entry.getKey(), entry.getValue());
        }
    }



    final Map<String, NativeFunction> natives = new HashMap<>();

    final Map<String, NativeClass> nativeClasses = new HashMap<>();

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

    /** the project files of packages that were loaded already */
    Set<File> loaded = new HashSet<>();

    /** the project's [package] of a {@value #FILE_NAME}, null for the former format */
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
     * A dependency of the [dependencies] of a {@value #FILE_NAME}.
     * @param name the name of the package, e.g. {@code regex}
     * @param version the required version of an installed package ({@code regex = "1.2"}), or null
     * @param path the directory of a dependency of a path ({@code mylib = { path = "../mylib" }}), or null
     */
    public record Dependency(String name, String version, Path path) {
    }

    /** The project file, or null for a project made in code. */
    public Path getFile() {
        return file;
    }

    /** The [package] of a {@value #FILE_NAME}, or null (a project file of the former format). */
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
     * @param name the name of a native function
     * @return its Java implementation of a {@code native} line of the project file (or of a package) or null
     */
    public NativeFunction getNative(String name) {
        return natives.get(name);
    }

    /**
     * The Java implementation of a native function declared in a module: registered for the
     * module or a package it is part of ({@link com.tscript.runtime.tni.NativeModule}), for a
     * library package whose files the module includes, builtin, or of a {@code native} line.
     * @param module the module that declares the native function
     * @param name the name of the native function
     * @return the implementation or null
     */
    public NativeFunction getNative(String module, String name) {
        NativeFunction result = lookup(module, natives -> natives.getFunction(name));
        if (result == null) result = natives.get(name);
        return result != null ? result : NativeModules.anyBuiltin(natives -> natives.getFunction(name));
    }

    /**
     * @param name the name of a native class, as declared in Tscript ({@code native class Name})
     * @return its Java implementation of a {@code native} line of the project file (or of a package) or null
     */
    public NativeClass getNativeClass(String name) {
        return nativeClasses.get(name);
    }

    /** Like {@link #getNative(String, String)} for a native class. */
    public NativeClass getNativeClass(String module, String name) {
        NativeClass result = lookup(module, natives -> natives.getNativeClass(name));
        if (result == null) result = nativeClasses.get(name);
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

    /** Whether the coding style of the sources is checked ({@code checkstyle on}), as the reference implementation can. */
    public boolean isCheckstyleEnabled() {
        return checkstyle;
    }

    /** Whether the source directory belongs to a package (and not to the project itself). */
    public boolean isPackageSourcePath(String path) {
        return packageSourcePaths.contains(path) || packageSourcePaths.contains(Path.of(path).toAbsolutePath().toString());
    }
}
