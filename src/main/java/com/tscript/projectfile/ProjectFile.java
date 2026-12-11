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

public class ProjectFile {


    public static ProjectFile parse(String filePath){
        return parse(filePath, new HashSet<>());
    }

    private static ProjectFile parse(String fileName, Set<File> loaded) {
        int lineNum = 0;
        try {
            ProjectFile projectFile = new ProjectFile();
            projectFile.loaded = loaded;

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
        catch (Exception e) {
            throw new InvalidProjectFileException("In line " + lineNum + ": " + e.getMessage(), e);
        }
    }

    /**
     * Adds a package (a directory like the Tscript Development Kit): its project files (natives),
     * the directories of its sources and of its compiled modules.
     */
    private static void addPackage(ProjectFile projectFile, String dirName, Set<File> loaded) throws Exception {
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



    private final Map<String, NativeFunction> natives = new HashMap<>();

    private final Map<String, NativeClass> nativeClasses = new HashMap<>();

    private final Set<String> sourcePaths = new HashSet<>();

    /** the natives of library packages by module name */
    private final Map<String, ModuleNatives> moduleNatives = new HashMap<>();

    /** the library packages whose natives were added */
    private final Set<String> loadedPackages = new HashSet<>();

    /** the library packages whose files a module includes, by module name */
    private final Map<String, Set<String>> includedPackages = new HashMap<>();

    private String fragmentPath;

    private String inspectionPath;

    private final Set<File> roots = new HashSet<>();

    private String bootModule;

    private boolean jitEnabled = true;

    private boolean checkstyle = false;

    /** the source directories of packages (e.g. the tdk), they are not style checked */
    private final Set<String> packageSourcePaths = new HashSet<>();

    /** the project files of packages that were loaded already */
    private Set<File> loaded = new HashSet<>();

    private ProjectFile() {}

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
