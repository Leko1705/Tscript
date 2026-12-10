package com.tscript.cli;

import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;
import com.tscript.runtime.VMFactory;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.debugger.ConsoleDebugger;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.remote.SocketDebugger;
import picocli.CommandLine;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;

@CommandLine.Command(
        name = "tscript runtime",
        version = "tscript runtime 1.0",
        mixinStandardHelpOptions = true,
        description = "Compiler of the tscript programming language")
public class tscript implements Callable<Integer> {

    public static void main(String[] args) {
        int exitCode = new CommandLine(new tscript()).execute(args);
        // keep the drawings of canvas and turtle visible until their window is closed
        com.tscript.runtime.view.GraphicsContext.awaitWindowsClosed();
        System.exit(exitCode);
    }

    @CommandLine.Option(names = {"-p", "--project"}, description = "project file to execute", paramLabel = "project file")
    File projectFile;

    @CommandLine.Option(names = {"-m", "--module"}, description = "module to execute", paramLabel = "module name")
    String bootModule;

    @CommandLine.Option(names = {"-r", "--root"}, description = "root directory", paramLabel = "root directory")
    File root;

    @CommandLine.Option(names = {"-d", "--debug"}, description = "run in debug mode")
    boolean debug;

    @CommandLine.Option(names = {"--debug-port"}, paramLabel = "port",
            description = "run in debug mode, controlled by a debugger (e.g. an IDE) that connects to this port")
    Integer debugPort;

    @CommandLine.Option(names = {"--debug-timeout"}, paramLabel = "seconds", defaultValue = "60",
            description = "how long to wait for the debugger to connect (with --debug-port; 0 waits forever)")
    int debugTimeout;

    @CommandLine.Option(names = {"--package"}, paramLabel = "directory",
            description = "adds a package to the project, like a 'package' line in the project file (repeatable)")
    List<File> packages = new ArrayList<>();

    private Debugger debugger() {
        if (debugPort != null) return new SocketDebugger(debugPort, debugTimeout * 1000L, System.err);
        if (debug) return new ConsoleDebugger();
        return null;
    }

    @Override
    public Integer call() throws Exception {

        if (projectFile == null && bootModule == null) {
            System.err.println("required either -p or -f option");
            return -1;
        }
        if (projectFile != null && bootModule != null) {
            System.err.println("can not set both options -p and -f");
            return -1;
        }

        if (root == null) {
            root = new File(System.getProperty("user.dir"));
        }

        if (projectFile != null){
            return runProjectFile();
        }
        else {
            return runCustom();
        }
    }

    private int runProjectFile(){
        ProjectFile pf;
        try {
            pf = ProjectFile.parse(projectFile.getAbsolutePath());
            for (File directory : packages) pf.addPackage(directory.getAbsolutePath());
        }
        catch (Exception e){
            System.err.println(e.getMessage());
            return -1;
        }

        Debugger debugger = debugger();
        if (debugger != null){
            return ProjectFileRunner.runDebugTscriptProject(pf, debugger, new HashSet<>());
        }
        else {
            return ProjectFileRunner.runTscriptProject(pf);
        }
    }

    private int runCustom(){
        TscriptVM vm = VMFactory.newRunnableTscriptVM(root, System.out, System.err);
        Debugger debugger = debugger();
        if (debugger != null){
            vm.setDebugger(debugger);
        }
        return vm.execute(bootModule);
    }
}
