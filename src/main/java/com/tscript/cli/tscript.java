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
        subcommands = {tscript.Self.class, tscript.Migrate.class})
public class tscript implements Callable<Integer> {

    public static void main(String[] args) {
        int exitCode = new CommandLine(new tscript()).execute(args);
        // keep the drawings of canvas and turtle visible until their window is closed
        com.tscript.runtime.view.GraphicsContext.awaitWindowsClosed();
        System.exit(exitCode);
    }

    @CommandLine.Option(names = {"-p", "--project"}, paramLabel = "project file",
            description = "the project to run: its " + ProjectFile.FILE_NAME + " or its directory"
                    + " (default: the " + ProjectFile.FILE_NAME + " of the working directory or of a directory above it)")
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

        if (projectFile != null && bootModule != null) {
            System.err.println("can not set both options -p and -m");
            return -1;
        }
        if (projectFile == null && bootModule == null) {
            java.nio.file.Path found = ProjectFile.find(java.nio.file.Path.of(System.getProperty("user.dir")));
            if (found == null) {
                System.err.println("no " + ProjectFile.FILE_NAME + " in this directory or above it: run 'tscript -p <project>' or 'tscript -m <module>'");
                return -1;
            }
            projectFile = found.toFile();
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
            if (ProjectFile.isLegacy(projectFile.toPath())) {
                System.err.println("warning: " + projectFile.getName() + " has the former format of project files:"
                        + " 'tscript migrate " + projectFile.getPath() + "' converts it to " + ProjectFile.FILE_NAME);
            }
            for (String warning : pf.getWarnings()) System.err.println("warning: " + warning);
        }
        catch (Exception e){
            System.err.println("error: " + e.getMessage());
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

    /** {@code tscript migrate}: converts a project file of the former format, see {@link ProjectFileMigration}. */
    @CommandLine.Command(name = "migrate", mixinStandardHelpOptions = true,
            description = "converts a project file of the former format (.tsrt) to " + ProjectFile.FILE_NAME
                    + " in the same directory; relative paths in it are taken as relative to the working directory, as 'tscript -p' does")
    static final class Migrate implements Callable<Integer> {

        @CommandLine.Parameters(paramLabel = "project file", description = "the .tsrt file")
        java.nio.file.Path legacy;

        @Override
        public Integer call() {
            try {
                java.nio.file.Path written = com.tscript.projectfile.ProjectFileMigration.migrate(legacy,
                        java.nio.file.Path.of(System.getProperty("user.dir")));
                System.out.println("written " + written + " (" + legacy.getFileName() + " can be deleted)");
                return 0;
            }
            catch (java.io.IOException | IllegalArgumentException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
        }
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

        @CommandLine.Option(names = {"--modify-path"},
                description = "puts 'tscript' on the PATH: a link in ~/.local/bin if that is on the PATH, else an entry"
                        + " in the startup file of the shell (on Windows: the user's Path)")
        boolean modifyPath;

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
                Installer.install(target, jar, System.out, modifyPath ? PathSetup.Environment.current() : null);
                return 0;
            }
            catch (java.io.IOException e) {
                System.err.println("installation failed: " + e.getMessage());
                return 1;
            }
        }
    }
}
