package com.tscript.projectfile;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.SourceScanner;
import com.tscript.compiler.tools.SupportedTools;
import com.tscript.compiler.tools.Tool;
import com.tscript.compiler.tools.ToolFactory;
import com.tscript.library.LibraryException;
import com.tscript.library.TscriptLibraries;
import com.tscript.runtime.VMFactory;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.Debugger;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class ProjectFileRunner {

    public static int runTscriptProject(ProjectFile projectFile) {
        return runTscriptProject(projectFile, null, null);
    }

    public static int runDebugTscriptProject(ProjectFile projectFile, Debugger debugger, Set<BreakPoint> breakPoints) {
        Objects.requireNonNull(debugger, "use runTscriptProject(ProjectFile) instead");
        return runTscriptProject(projectFile, debugger, breakPoints);
    }

    private static int runTscriptProject(ProjectFile projectFile, Debugger debugger, Set<BreakPoint> breakPoints) {

        Tool compiler = ToolFactory.createDefaultTscriptCompiler();
        Tool inspector = ToolFactory.loadTool(SupportedTools.TSCRIPT_BC_INSPECTOR);

        TscriptLibraries libraries = TscriptLibraries.fromEnvironment();
        // the names of the modules compiled from the project's sources and the imports of them
        Set<String> provided = new HashSet<>();
        Deque<String> imports = new ArrayDeque<>();

        try {
            deleteAll(projectFile.getFragmentPath());
            deleteAll(projectFile.getInspectionPath());

            // a file is compiled once, also if source directories are nested
            Set<Path> compiled = new HashSet<>();
            for (String sourcePath : new TreeSet<>(projectFile.getSourcePaths())) {
                List<Path> files;
                try (var stream = Files.walk(Path.of(sourcePath))) {
                    files = stream.filter(path -> path.toFile().getName().endsWith(".tscript")).sorted().toList();
                }
                boolean checkstyle = projectFile.isCheckstyleEnabled() && !projectFile.isPackageSourcePath(sourcePath);
                for (Path path : files) {
                    if (!compiled.add(path.toAbsolutePath().normalize())) continue;
                    File file = path.toFile();
                    try {
                        // the module is named after its path in the source directory
                        String location = TscriptLibraries.moduleNameOf(Path.of(sourcePath), path);
                        File outFile = compile(compiler, inspector, projectFile, file, location, checkstyle);
                        String module = readModuleName(outFile);
                        if (location != null && module != null && !module.equals(location)) {
                            System.err.println("warning: the module is declared as '" + module + "' but its location makes it module '"
                                    + location + "'; declare it as 'module " + location + ";' or remove the declaration"
                                    + " (this will be an error in a later version)");
                            System.err.println("in " + file.getAbsolutePath());
                        }
                        if (!libraries.isEmpty()) {
                            if (module != null) provided.add(module);
                            SourceScanner.SourceInfo info = SourceScanner.scan(path);
                            imports.addAll(info.imports());
                            addIncludedPackages(projectFile, libraries, module, info.includedFiles());
                        }
                    }
                    catch (CompileException e) {
                        reportCompileError(file, e);
                        return COMPILE_ERROR_EXIT_CODE;
                    }
                }
            }

            if (!libraries.isEmpty() && projectFile.getFragmentPath() != null) {
                int exitCode = compileLibraryModules(compiler, projectFile, libraries, provided, imports);
                if (exitCode != 0) return exitCode;
            }
        }
        catch (IOException e) {
            System.err.println("error: " + e.getMessage());
            return COMPILE_ERROR_EXIT_CODE;
        }
        catch (LibraryException | IllegalStateException e) {
            System.err.println("error: " + e.getMessage());
            return COMPILE_ERROR_EXIT_CODE;
        }

        if (projectFile.getBootModule() == null) {
            System.err.println("error: the project has no module to run: set 'main' in [run] of " + ProjectFile.FILE_NAME);
            return COMPILE_ERROR_EXIT_CODE;
        }

        TscriptVM vm = VMFactory.newRunnableTscriptVM(projectFile.getRoots(), System.out, System.err);
        vm.setBuildFile(projectFile);
        vm.setJitEnabled(projectFile.isJitEnabled());
        if (debugger != null){
            vm.setDebugger(debugger);
            vm.setBreakPoints(breakPoints);
        }
        return vm.execute(projectFile.getBootModule());
    }

    /** The exit code of a program that could not be compiled. */
    public static final int COMPILE_ERROR_EXIT_CODE = 1;

    /**
     * Compiles a source file of the project.
     * @param location the module name its path gives it, or null: a file without {@code module}
     *                 declaration is named so (else after the file)
     */
    private static File compile(Tool compiler, Tool inspector, ProjectFile projectFile, File file, String location,
                                boolean checkstyle) throws IOException {
        // named after the module: packages have several __init__.tscript files
        String outName = location != null ? location + ".tscript" : file.getName();
        File outFile = new File(projectFile.getFragmentPath() + File.separator + outName + "c");
        outFile.getParentFile().mkdirs();
        List<String> args = new ArrayList<>(List.of("--source", file.getAbsolutePath()));
        if (location != null) args.addAll(List.of("--module-name", location));
        if (checkstyle) args.add("--checkstyle");
        try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(outFile)) {
            compiler.run(in, out, args.toArray(new String[0]));
        }

        if (projectFile.getInspectionPath() != null) {
            File inspectionFile = new File(projectFile.getInspectionPath() + File.separator + outName + "i");
            inspectionFile.getParentFile().mkdirs();
            try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(inspectionFile)) {
                inspector.run(in, out, location != null
                        ? new String[]{"--source", file.getAbsolutePath(), "--module-name", location}
                        : new String[]{"--source", file.getAbsolutePath()});
            }
        }
        return outFile;
    }

    /** The directory in the output directory that the modules of the library roots are compiled to. */
    public static final String LIBRARY_OUTPUT = "lib";

    /**
     * Compiles the modules of the library roots ({@code TSCRIPT_HOME}, {@code TSCRIPT_PATH})
     * that the project imports (also indirectly) and that are not part of the project, and adds
     * the natives of their packages.
     * @param provided the modules compiled already
     * @param imports the imported names
     * @return 0 or the exit code of a compile error
     */
    private static int compileLibraryModules(Tool compiler, ProjectFile projectFile, TscriptLibraries libraries,
                                             Set<String> provided, Deque<String> imports) throws IOException {
        Path output = Path.of(projectFile.getFragmentPath(), LIBRARY_OUTPUT);
        deleteAll(output.toString());
        boolean compiledAny = false;

        while (!imports.isEmpty()) {
            String[] chain = imports.pop().split("[.]");
            // the longest prefix that is a module, as the runtime imports it
            for (int length = chain.length; length >= 1; length--) {
                String name = String.join(".", Arrays.copyOf(chain, length));
                if (provided.contains(name)) break;
                TscriptLibraries.LibraryModule module = libraries.findModule(name);
                if (module == null) continue;
                provided.add(name);

                File source = module.source().toFile();
                File outFile = output.resolve(name + ".tscriptc").toFile();
                outFile.getParentFile().mkdirs();
                try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(outFile)) {
                    compiler.run(in, out, new String[]{"--source", source.getAbsolutePath(), "--library-module", name});
                    SourceScanner.SourceInfo info = SourceScanner.scan(module.source());
                    imports.addAll(info.imports());
                    addIncludedPackages(projectFile, libraries, name, info.includedFiles());
                }
                catch (CompileException e) {
                    reportCompileError(source, e);
                    return COMPILE_ERROR_EXIT_CODE;
                }
                projectFile.addLibraryPackage(module.packageName(), module.nativeJars());
                compiledAny = true;
                break;
            }
        }

        if (compiledAny) projectFile.addRoot(output.toFile());
        return 0;
    }

    /** The natives of library files that a module includes are the ones of their packages. */
    private static void addIncludedPackages(ProjectFile projectFile, TscriptLibraries libraries, String module, List<Path> includedFiles) {
        if (module == null) return;
        for (Path included : includedFiles) {
            TscriptLibraries.LibraryModule library = libraries.moduleOf(included);
            if (library == null) continue;
            projectFile.addLibraryPackage(library.packageName(), library.nativeJars());
            projectFile.addIncludedPackage(module, library.packageName());
        }
    }

    /** The name of the module in a compiled file (stored after the magic number). */
    private static String readModuleName(File compiled) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(compiled))) {
            if (in.readNBytes(4).length != 4) return null;
            ByteArrayOutputStream name = new ByteArrayOutputStream();
            int b;
            while ((b = in.read()) > 0) name.write(b);
            return name.toString(java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    /**
     * Prints a compile error without a Java stack trace:
     * <pre>
     * compile error: can not find symbol 'x'
     * in /path/to/main.tscript (line: 3)
     * </pre>
     */
    public static void reportCompileError(File file, CompileException e) {
        System.err.println("compile error: " + e.message);
        String path = e.file != null ? e.file : file.getAbsolutePath();
        System.err.println("in " + path + " (line: " + e.location.line() + ")");
    }

    private static void deleteAll(String dir) throws IOException {
        if (dir == null || !Files.isDirectory(Path.of(dir))) return;
        Files.list(Path.of(dir)).forEach(path -> {
            File file = path.toFile();
            if (file.isFile())
                file.delete();
        });
    }

}
