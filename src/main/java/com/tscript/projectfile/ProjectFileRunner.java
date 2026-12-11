package com.tscript.projectfile;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.SupportedTools;
import com.tscript.compiler.tools.Tool;
import com.tscript.compiler.tools.ToolFactory;
import com.tscript.runtime.VMFactory;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.Debugger;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;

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

        try {
            deleteAll(projectFile.getFragmentPath());
            deleteAll(projectFile.getInspectionPath());

            for (String sourcePath : projectFile.getSourcePaths()) {
                List<Path> files;
                try (var stream = Files.walk(Path.of(sourcePath))) {
                    files = stream.filter(path -> path.toFile().getName().endsWith(".tscript")).sorted().toList();
                }
                boolean checkstyle = projectFile.isCheckstyleEnabled() && !projectFile.isPackageSourcePath(sourcePath);
                for (Path path : files) {
                    File file = path.toFile();
                    try {
                        compile(compiler, inspector, projectFile, file, checkstyle);
                    }
                    catch (CompileException e) {
                        reportCompileError(file, e);
                        return COMPILE_ERROR_EXIT_CODE;
                    }
                }
            }
        }
        catch (IOException e) {
            System.err.println("error: " + e.getMessage());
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

    private static void compile(Tool compiler, Tool inspector, ProjectFile projectFile, File file, boolean checkstyle) throws IOException {
        File outFile = new File(projectFile.getFragmentPath() + File.separator + file.getName() + "c");
        outFile.getParentFile().mkdirs();
        String[] args = checkstyle
                ? new String[]{"--source", file.getAbsolutePath(), "--checkstyle"}
                : new String[]{"--source", file.getAbsolutePath()};
        try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(outFile)) {
            compiler.run(in, out, args);
        }

        if (projectFile.getInspectionPath() != null) {
            outFile = new File(projectFile.getInspectionPath() + File.separator + file.getName() + "i");
            outFile.getParentFile().mkdirs();
            try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(outFile)) {
                inspector.run(in, out, new String[]{"--source", file.getAbsolutePath()});
            }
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
