package com.tscript.intellij;

import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.run.TscriptRunConfiguration;
import com.tscript.intellij.run.TscriptRunConfigurationType;

import java.io.File;

public class TscriptRunTest extends BasePlatformTestCase {

    /** Runs a project (with an included file) with the bundled runtime. */
    public void testRunExampleProject() throws Exception {
        // a project of its own: the example project of the repository changes (it is a graphical game now)
        File root = java.nio.file.Files.createTempDirectory("tscript-run").toFile();
        File src = new File(root, "src");
        assertTrue(src.mkdirs());
        java.nio.file.Files.writeString(new File(src, "main.tscript").toPath(), "include \"lib.tscript\";\nprint(add(2, 3));\n");
        java.nio.file.Files.writeString(new File(src, "lib.tscript").toPath(), "function add(a, b) { return a + b; }\n");
        java.nio.file.Files.writeString(new File(root, "tscript.toml").toPath(), "[run]\nmain = \"main\"\n");
        RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject())
                .createConfiguration("example", TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(new File(root, "tscript.toml").getAbsolutePath());
        configuration.setWorkingDirectory(root.getAbsolutePath());
        configuration.checkConfiguration();

        GeneralCommandLine commandLine = TscriptCommandLineState.createCommandLine(configuration);
        ProcessOutput output = new CapturingProcessHandler(commandLine).runProcess(120_000);
        assertEquals(output.getStderr(), 0, output.getExitCode());
        assertTrue(output.getStdout(), output.getStdout().startsWith("5"));
    }

    /** Runs a project of a tscript.toml (paths relative to it, the run configuration's working directory elsewhere). */
    public void testRunTscriptToml() throws Exception {
        java.nio.file.Path root = java.nio.file.Files.createTempDirectory("tscript-run-toml");
        java.nio.file.Files.createDirectories(root.resolve("src"));
        java.nio.file.Files.writeString(root.resolve("src/main.tscript"), "import threading.Thread;\nprint(\"toml \" + (1 + 1));\n");
        java.nio.file.Files.writeString(root.resolve("tscript.toml"), "[run]\nmain = \"main\"\n");
        RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject())
                .createConfiguration("toml", TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(root.resolve("tscript.toml").toString());
        configuration.setWorkingDirectory(java.nio.file.Files.createTempDirectory("elsewhere").toString());
        configuration.checkConfiguration();
        assertEquals(root.getFileName().toString(), configuration.suggestedName());

        GeneralCommandLine commandLine = TscriptCommandLineState.createCommandLine(configuration);
        ProcessOutput output = new CapturingProcessHandler(commandLine).runProcess(120_000);
        assertEquals(output.getStderr(), 0, output.getExitCode());
        assertTrue(output.getStdout(), output.getStdout().startsWith("toml 2"));
        assertTrue(java.nio.file.Files.exists(root.resolve("out/main.tscriptc")));
    }
}
