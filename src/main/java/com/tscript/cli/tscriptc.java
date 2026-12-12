package com.tscript.cli;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.projectfile.ProjectFileRunner;
import java.util.List;

import com.tscript.compiler.tools.SupportedTools;
import com.tscript.compiler.tools.Tool;
import com.tscript.compiler.tools.ToolFactory;
import picocli.CommandLine;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

@CommandLine.Command(
        name = "tscriptc",
        version = "tscriptc 1.0",
        mixinStandardHelpOptions = true,
        description = "Compiler of the tscript programming language")
public class tscriptc implements Callable<Integer> {

    public static void main(String[] args) {
        System.exit(new CommandLine(new tscriptc()).execute(args));
    }

    @CommandLine.Option(names = {"-f", "--file"}, description = "input file", paramLabel = "file or directory", required = true)
    File file;

    @CommandLine.Option(names = {"-o", "--output"}, description = "output directory for compilation value")
    public File outputDirectory;

    @CommandLine.Option(names = {"-i", "--inspect"}, description = "sets inspection mode")
    public boolean inspect;

    @CommandLine.Parameters
    public String[] args = {};

    @Override
    public Integer call() throws Exception {

        if (!file.exists()){
            System.err.println("file " + file + " does not exist");
            return -1;
        }

        if (outputDirectory == null){
            outputDirectory = new File(System.getProperty("user.dir"));
        }

        if (!outputDirectory.exists()){
            System.err.println("directory " + file + " does not exist");
            return -1;
        }

        if (!outputDirectory.isDirectory()){
            System.err.println(file + " is not a directory");
            return -1;
        }

        ToolRunner tool = getToolRunner();

        if (file.isDirectory()){
            return compileDirectory(file, outputDirectory, tool, args);
        }
        else {
            return compileFile(file, file.getName(), outputDirectory, tool, args);
        }
    }

    private ToolRunner getToolRunner() {
        ToolRunner tool;
        if (inspect){
            tool = new ToolRunner() {
                @Override
                public void run(InputStream in, OutputStream out, String[] args) {
                    ToolFactory.loadTool(SupportedTools.TSCRIPT_BC_INSPECTOR).run(in, out, args);
                }

                @Override
                public String getOutputExtension() {
                    if (!outputDirectory.isDirectory()) return "";
                    return "i";
                }
            };
        }
        else {
            tool = new ToolRunner() {
                @Override
                public void run(InputStream in, OutputStream out, String[] args) {
                    ToolFactory.createDefaultTscriptCompiler().run(in, out, args);
                }

                @Override
                public String getOutputExtension() {
                    if (!outputDirectory.isDirectory()) return "";
                    return "c";
                }
            };
        }
        return tool;
    }

    private int compileDirectory(File dir, File out, ToolRunner tool, String[] args) {
        List<Path> files;
        try(Stream<Path> stream = Files.walk(dir.toPath())) {
            files = stream.filter(path -> path.toFile().getName().endsWith(".tscript")).sorted().toList();
        } catch (IOException e) {
            System.err.println(e.getMessage());
            return -1;
        }
        int exitCode = 0;
        for (Path path : files) {
            // a module is named after its path in the directory (games/tetris.tscript is games.tetris)
            String name = com.tscript.library.TscriptLibraries.moduleNameOf(dir.toPath(), path);
            String[] fileArgs = args == null ? new String[0] : args;
            if (name != null) {
                fileArgs = java.util.Arrays.copyOf(fileArgs, fileArgs.length + 2);
                fileArgs[fileArgs.length - 2] = "--module-name";
                fileArgs[fileArgs.length - 1] = name;
            }
            if (compileFile(path.toFile(), name != null ? name + ".tscript" : path.toFile().getName(), out, tool, fileArgs) != 0)
                exitCode = 1;
        }
        return exitCode;
    }

    /** @param outName the name of the output file, without the extension of the tool (packages have several __init__.tscript) */
    private int compileFile(File file, String outName, File out, ToolRunner tool, String[] args) {
        try {
            String outPath = out.getAbsolutePath() + File.separator + outName + tool.getOutputExtension();
            // the source file is stored in the module as debug info
            String[] toolArgs = args == null ? new String[0] : args;
            toolArgs = java.util.Arrays.copyOf(toolArgs, toolArgs.length + 2);
            toolArgs[toolArgs.length - 2] = "--source";
            toolArgs[toolArgs.length - 1] = file.getAbsolutePath();
            try (InputStream in = new FileInputStream(file); OutputStream o = new FileOutputStream(outPath)) {
                tool.run(in, o, toolArgs);
            }
            return 0;
        } catch (CompileException e) {
            ProjectFileRunner.reportCompileError(file, e);
            return 1;
        } catch (IOException e) {
            System.err.println(e.getMessage());
            return -1;
        }
    }


    private interface ToolRunner extends Tool {

        void run(InputStream in, OutputStream out, String[] args);

        String getOutputExtension();
    }

}
