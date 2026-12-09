package com.tscript.intellij.debugger;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.ExecutionResult;
import com.intellij.execution.configurations.RunProfile;
import com.intellij.execution.configurations.RunProfileState;
import com.intellij.execution.configurations.RunnerSettings;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.execution.runners.GenericProgramRunner;
import com.intellij.execution.ui.RunContentDescriptor;
import com.intellij.util.net.NetUtils;
import com.intellij.xdebugger.XDebugProcess;
import com.intellij.xdebugger.XDebugProcessStarter;
import com.intellij.xdebugger.XDebugSession;
import com.intellij.xdebugger.XDebuggerManager;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.run.TscriptRunConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Debugs Tscript run configurations: starts the program with {@code --debug-port} and a
 * {@link TscriptDebugProcess} that connects to it.
 */
public class TscriptDebugRunner extends GenericProgramRunner<RunnerSettings> {

    @Override
    public @NotNull String getRunnerId() {
        return "TscriptDebugRunner";
    }

    @Override
    public boolean canRun(@NotNull String executorId, @NotNull RunProfile profile) {
        return DefaultDebugExecutor.EXECUTOR_ID.equals(executorId) && profile instanceof TscriptRunConfiguration;
    }

    @Override
    protected @Nullable RunContentDescriptor doExecute(@NotNull RunProfileState state, @NotNull ExecutionEnvironment environment)
            throws ExecutionException {
        if (!(state instanceof TscriptCommandLineState commandLineState)) return null;
        int port;
        try {
            port = NetUtils.findAvailableSocketPort();
        }
        catch (IOException e) {
            throw new ExecutionException("No free port for the debugger: " + e.getMessage(), e);
        }
        commandLineState.setDebugPort(port);
        ExecutionResult result = commandLineState.execute(environment.getExecutor(), this);

        XDebugSession session = XDebuggerManager.getInstance(environment.getProject()).startSession(environment, new XDebugProcessStarter() {
            @Override
            public @NotNull XDebugProcess start(@NotNull XDebugSession session) {
                return new TscriptDebugProcess(session, result, port);
            }
        });
        return session.getRunContentDescriptor();
    }
}
