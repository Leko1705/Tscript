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
        versionProvider = tscript.Version.class,
        mixinStandardHelpOptions = true,
        description = "Compiler of the tscript programming language",
        subcommands = {tscript.Self.class})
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

    /** {@code tscript --version}: the release of the runtime. */
    static final class Version implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            return new String[]{"tscript " + Installer.version()};
        }
    }

    /**
     * {@code tscript self ...}: manages the installation of Tscript itself ({@code tscript install}
     * is reserved for installing packages).
     */
    @CommandLine.Command(name = "self", mixinStandardHelpOptions = true,
            description = "manages the installation of Tscript itself",
            subcommands = {Install.class})
    static final class Self implements Callable<Integer> {
        @Override
        public Integer call() {
            new CommandLine(this).usage(System.out);
            return 0;
        }
    }

    /** {@code tscript self install}: installs this runtime and its builtin modules, see {@link Installer}. */
    @CommandLine.Command(name = "install", mixinStandardHelpOptions = true,
            description = "installs this runtime: launch scripts, the runtime and the builtin modules into the Tscript home"
                    + " (TSCRIPT_HOME, default ~/.tscript); installed packages are kept")
    static final class Install implements Callable<Integer> {

        @CommandLine.Option(names = {"--home"}, paramLabel = "directory",
                description = "the Tscript home to install into (default: TSCRIPT_HOME or ~/.tscript)")
        java.nio.file.Path home;

        @Override
        public Integer call() {
            java.nio.file.Path target = home != null ? home : com.tscript.library.TscriptLibraries.home();
            if (target == null) {
                System.err.println("no Tscript home: set TSCRIPT_HOME or use --home");
                return 1;
            }
            java.nio.file.Path jar = Installer.runningJar();
            if (jar == null) {
                System.err.println("the runtime is not run from a jar: build it with './gradlew tscriptJar' and run 'java -jar build/libs/tscript.jar self install'");
                return 1;
            }
            try {
                Installer.install(target, jar, System.out);
                return 0;
            }
            catch (java.io.IOException e) {
                System.err.println("installation failed: " + e.getMessage());
                return 1;
            }
        }
    }
}
