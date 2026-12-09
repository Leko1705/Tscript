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

    /** Runs the example project of the repository with the bundled runtime. */
    public void testRunExampleProject() throws Exception {
        File root = TscriptTestUtil.repositoryRoot();
        RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject())
                .createConfiguration("example", TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile("exampleProject/project.tsrt");
        configuration.setWorkingDirectory(root.getAbsolutePath());
        configuration.checkConfiguration();

        GeneralCommandLine commandLine = TscriptCommandLineState.createCommandLine(configuration);
        ProcessOutput output = new CapturingProcessHandler(commandLine).runProcess(120_000);
        assertEquals(output.getStderr(), 0, output.getExitCode());
        assertTrue(output.getStdout(), output.getStdout().startsWith("5"));
    }
}
