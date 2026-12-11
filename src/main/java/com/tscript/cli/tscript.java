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
        name = "tscript",
        versionProvider = tscript.Version.class,
        mixinStandardHelpOptions = true,
        description = "The runtime of the Tscript programming language: 'tscript run' runs the project of the working directory",
        subcommands = {tscript.Run.class, tscript.Self.class, tscript.Migrate.class})
public class tscript implements Callable<Integer> {

    public static void main(String[] args) {
        int exitCode = new CommandLine(new tscript()).execute(args);
        // keep the drawings of canvas and turtle visible until their window is closed
        com.tscript.runtime.view.GraphicsContext.awaitWindowsClosed();
        System.exit(exitCode);
    }

    @Override
    public Integer call() {
        // running needs 'tscript run': plain 'tscript' only shows what it can do
        new CommandLine(this).usage(System.out);
        return 0;
    }

    /**
     * {@code tscript run [project]}: runs a project, by default the one of the working directory
     * (its {@code tscript.toml} or the one of a directory above it), or a compiled module with {@code -m}.
     */
    @CommandLine.Command(name = "run", mixinStandardHelpOptions = true,
            description = "runs a project: the " + ProjectFile.FILE_NAME + " of the given directory, or of the working directory"
                    + " (or of a directory above it); with -m a compiled module instead")
    static final class Run implements Callable<Integer> {

        @CommandLine.Parameters(arity = "0..1", paramLabel = "project",
                description = "the project to run: its directory or its " + ProjectFile.FILE_NAME
                        + " (default: the working directory)")
        File project;

        @CommandLine.Option(names = {"-m", "--module"}, description = "runs this compiled module instead of a project",
                paramLabel = "module name")
        String bootModule;

        @CommandLine.Option(names = {"-r", "--root"}, paramLabel = "root directory",
                description = "the directory of the compiled modules (with -m; default: the working directory)")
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
                description = "adds a package to the project, like a dependency with a path in " + ProjectFile.FILE_NAME + " (repeatable)")
        List<File> packages = new ArrayList<>();

        private Debugger debugger() {
            if (debugPort != null) return new SocketDebugger(debugPort, debugTimeout * 1000L, System.err);
            if (debug) return new ConsoleDebugger();
            return null;
        }

        @Override
        public Integer call() {
            java.nio.file.Path workingDirectory = java.nio.file.Path.of(System.getProperty("user.dir"));
            if (bootModule != null) {
                if (project != null) {
                    System.err.println("error: give either a project or a module (-m), not both");
                    return -1;
                }
                return runModule(root != null ? root : workingDirectory.toFile());
            }

            java.nio.file.Path projectFile;
            if (project == null) {
                projectFile = ProjectFile.find(workingDirectory);
                if (projectFile == null) {
                    System.err.println("error: no " + ProjectFile.FILE_NAME + " in this directory or above it:"
                            + " run 'tscript run <project>' or 'tscript run -m <module>'");
                    return -1;
                }
            }
            else {
                projectFile = workingDirectory.resolve(project.toPath());
            }
            return runProject(projectFile);
        }

        private int runProject(java.nio.file.Path projectFile) {
            ProjectFile pf;
            try {
                pf = ProjectFile.parse(projectFile.toAbsolutePath().toString());
                for (File directory : packages) pf.addPackage(directory.getAbsolutePath());
                if (ProjectFile.isLegacy(projectFile)) {
                    System.err.println("warning: " + projectFile.getFileName() + " has the former format of project files:"
                            + " 'tscript migrate " + projectFile + "' converts it to " + ProjectFile.FILE_NAME);
                }
                for (String warning : pf.getWarnings()) System.err.println("warning: " + warning);
            }
            catch (Exception e) {
                System.err.println("error: " + e.getMessage());
                return -1;
            }

            Debugger debugger = debugger();
            if (debugger != null) {
                return ProjectFileRunner.runDebugTscriptProject(pf, debugger, new HashSet<>());
            }
            return ProjectFileRunner.runTscriptProject(pf);
        }

        private int runModule(File root) {
            TscriptVM vm = VMFactory.newRunnableTscriptVM(root, System.out, System.err);
            Debugger debugger = debugger();
            if (debugger != null) {
                vm.setDebugger(debugger);
            }
            return vm.execute(bootModule);
        }
    }

    /** {@code tscript migrate}: converts a project file of the former format, see {@link ProjectFileMigration}. */
    @CommandLine.Command(name = "migrate", mixinStandardHelpOptions = true,
            description = "converts a project file of the former format (.tsrt) to " + ProjectFile.FILE_NAME
                    + " in the same directory; relative paths in it are taken as relative to the working directory, as 'tscript run' does")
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
