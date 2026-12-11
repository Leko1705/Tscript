package com.tscript.intellij.run;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.CommandLineState;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.configurations.ParametersList;
import com.intellij.execution.process.KillableColoredProcessHandler;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.execution.process.ProcessTerminatedListener;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.util.text.StringUtil;
import com.tscript.intellij.tdk.TscriptTdk;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Starts the Tscript runtime that is bundled with the plugin:
 * {@code java -cp <runtime> com.tscript.cli.tscript run <project file>}.
 */
public class TscriptCommandLineState extends CommandLineState {

    public static final String MAIN_CLASS = "com.tscript.cli.tscript";

    private final TscriptRunConfiguration configuration;
    /** the port the program's debugger listens on, {@code null} when not debugging */
    private Integer debugPort;

    protected TscriptCommandLineState(@NotNull TscriptRunConfiguration configuration, @NotNull ExecutionEnvironment environment) {
        super(environment);
        this.configuration = configuration;
        addConsoleFilters(new TscriptConsoleFilter(configuration.getProject()));
    }

    /** Starts the program in debug mode, controlled by a debugger connecting to the given port. */
    public void setDebugPort(int port) {
        this.debugPort = port;
    }

    @Override
    protected @NotNull ProcessHandler startProcess() throws ExecutionException {
        GeneralCommandLine commandLine = createCommandLine(configuration, debugPort);
        KillableColoredProcessHandler handler = new KillableColoredProcessHandler(commandLine);
        ProcessTerminatedListener.attach(handler);
        return handler;
    }

    public static @NotNull GeneralCommandLine createCommandLine(@NotNull TscriptRunConfiguration configuration) throws ExecutionException {
        return createCommandLine(configuration, null);
    }

    /**
     * @param debugPort if not {@code null}, the program runs in debug mode and waits for a
     *                  debugger to connect to this port (see {@code TscriptDebugRunner})
     */
    public static @NotNull GeneralCommandLine createCommandLine(@NotNull TscriptRunConfiguration configuration,
                                                                @Nullable Integer debugPort) throws ExecutionException {
        File projectFile = configuration.getProjectFileAsFile();
        if (projectFile == null || !projectFile.isFile()) {
            throw new ExecutionException("Tscript project file not found: " + configuration.getProjectFile());
        }
        String java = findJavaExecutable(configuration.getJrePath());
        if (java == null) throw new ExecutionException("Can not find a java executable" +
                (StringUtil.isEmptyOrSpaces(configuration.getJrePath()) ? "" : " in " + configuration.getJrePath()));

        GeneralCommandLine commandLine = new GeneralCommandLine();
        commandLine.setExePath(java);
        commandLine.setCharset(StandardCharsets.UTF_8);
        String workingDirectory = configuration.getEffectiveWorkingDirectory();
        if (workingDirectory != null) commandLine.setWorkDirectory(workingDirectory);

        ParametersList parameters = commandLine.getParametersList();
        parameters.add("-Dfile.encoding=UTF-8");
        parameters.add("-Dstdout.encoding=UTF-8");
        parameters.add("-Dstderr.encoding=UTF-8");
        // the library roots of the IDE (the program inherits TSCRIPT_HOME and TSCRIPT_PATH of
        // the IDE's environment; settings by system properties of the IDE are passed on)
        for (String property : new String[]{com.tscript.library.TscriptLibraries.HOME_PROPERTY, com.tscript.library.TscriptLibraries.PATH_PROPERTY}) {
            String value = System.getProperty(property);
            if (value != null) parameters.add("-D" + property + "=" + value);
        }
        if (!StringUtil.isEmptyOrSpaces(configuration.getVmOptions())) parameters.addParametersString(configuration.getVmOptions());
        // canvas and turtle are shown in the "Tscript Graphics" tool window
        try {
            int port = com.tscript.intellij.graphics.TscriptGraphicsService.getInstance(configuration.getProject()).getPort();
            parameters.add("-D" + com.tscript.runtime.view.GraphicsContext.VIEW_PORT_PROPERTY + "=" + port);
        }
        catch (java.io.IOException e) {
            // the graphics are shown in a window of the program instead
        }

        String classpath = runtimeClasspath();
        if (!StringUtil.isEmptyOrSpaces(configuration.getAdditionalClasspath())) {
            classpath += File.pathSeparator + configuration.getAdditionalClasspath().trim();
        }
        parameters.add("-cp");
        parameters.add(classpath);
        parameters.add(MAIN_CLASS);
        parameters.add("run");
        parameters.add(projectFile.getAbsolutePath());
        // the bundled Tscript Development Kit, unless the project brings its own
        if (!TscriptTdk.hasOwnTdk(projectFile.toPath(), workingDirectory == null ? null : Path.of(workingDirectory))) {
            try {
                parameters.add("--package");
                parameters.add(TscriptTdk.getDirectory().toString());
            }
            catch (UncheckedIOException e) {
                throw new ExecutionException(e.getMessage() + ": " + e.getCause().getMessage(), e);
            }
        }
        if (debugPort != null) {
            parameters.add("--debug-port");
            parameters.add(String.valueOf(debugPort));
        }
        else if (configuration.isCommandLineDebugger()) {
            parameters.add("-d");
        }
        return commandLine;
    }

    /** The class path of the Tscript runtime that is bundled with this plugin. */
    public static @NotNull String runtimeClasspath() {
        Set<String> entries = new LinkedHashSet<>();
        String runtimeJar = PathManager.getJarPathForClass(com.tscript.cli.tscript.class);
        if (runtimeJar != null) {
            File runtime = new File(runtimeJar);
            File libDirectory = runtime.getParentFile();
            if (runtime.isFile() && libDirectory != null && libDirectory.isDirectory()) {
                // the plugin's lib directory contains the runtime and its dependencies (picocli, asm)
                File[] jars = libDirectory.listFiles((dir, name) -> name.endsWith(".jar"));
                if (jars != null) {
                    for (File jar : jars) entries.add(jar.getAbsolutePath());
                }
            }
            else entries.add(runtime.getAbsolutePath());
        }
        addJarOf(entries, "picocli.CommandLine");
        addJarOf(entries, "org.objectweb.asm.ClassVisitor");
        addJarOf(entries, "org.objectweb.asm.util.Printer");
        addJarOf(entries, "org.objectweb.asm.tree.ClassNode");
        addJarOf(entries, "org.objectweb.asm.tree.analysis.Analyzer");
        return String.join(File.pathSeparator, entries);
    }

    private static void addJarOf(Set<String> entries, String className) {
        try {
            Class<?> type = Class.forName(className, false, TscriptCommandLineState.class.getClassLoader());
            String path = PathManager.getJarPathForClass(type);
            if (path != null) entries.add(new File(path).getAbsolutePath());
        }
        catch (ClassNotFoundException | LinkageError ignored) {
            // optional dependency
        }
    }

    /** Finds bin/java in the given JRE/JDK home, or in the IDE's runtime if no home is given. */
    public static @Nullable String findJavaExecutable(@Nullable String jreHome) {
        String home = StringUtil.isEmptyOrSpaces(jreHome) ? System.getProperty("java.home") : jreHome.trim();
        if (home == null) return null;
        String executable = SystemInfo.isWindows ? "java.exe" : "java";
        File java = new File(home, "bin" + File.separator + executable);
        if (java.isFile()) return java.getAbsolutePath();
        File jreJava = new File(home, "jre" + File.separator + "bin" + File.separator + executable);
        return jreJava.isFile() ? jreJava.getAbsolutePath() : null;
    }
}
