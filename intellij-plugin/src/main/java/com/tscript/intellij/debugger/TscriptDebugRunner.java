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
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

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

        XDebugProcessStarter starter = new XDebugProcessStarter() {
            @Override
            public @NotNull XDebugProcess start(@NotNull XDebugSession session) {
                return new TscriptDebugProcess(session, result, port);
            }
        };
        XDebuggerManager manager = XDebuggerManager.getInstance(environment.getProject());
        RunContentDescriptor descriptor = startWithSessionBuilder(manager, environment, starter);
        if (descriptor != null) return descriptor;
        return manager.startSession(environment, starter).getRunContentDescriptor();
    }

    /**
     * Starts the session with {@code XDebuggerManager.newSessionBuilder} (IntelliJ 2026.1 and newer):
     * there {@code XDebugSession.getRunContentDescriptor()} is deprecated and reports an error in
     * the split debugger mode. Returns {@code null} if the IDE does not have the builder yet.
     */
    private static @Nullable RunContentDescriptor startWithSessionBuilder(XDebuggerManager manager, ExecutionEnvironment environment,
                                                                         XDebugProcessStarter starter) throws ExecutionException {
        Method newSessionBuilder;
        try {
            newSessionBuilder = XDebuggerManager.class.getMethod("newSessionBuilder", XDebugProcessStarter.class);
        }
        catch (NoSuchMethodException e) {
            return null;
        }
        try {
            // the methods of the public interfaces: their implementations may not be accessible
            Class<?> builderType = newSessionBuilder.getReturnType();
            Method startSession = builderType.getMethod("startSession");
            Object builder = newSessionBuilder.invoke(manager, starter);
            builder = builderType.getMethod("environment", ExecutionEnvironment.class).invoke(builder, environment);
            Object started = startSession.invoke(builder);
            return (RunContentDescriptor) startSession.getReturnType().getMethod("getRunContentDescriptor").invoke(started);
        }
        catch (InvocationTargetException e) {
            if (e.getCause() instanceof ExecutionException executionException) throw executionException;
            if (e.getCause() instanceof RuntimeException runtimeException) throw runtimeException;
            throw new ExecutionException(e.getCause());
        }
        catch (ReflectiveOperationException e) {
            throw new ExecutionException("Can not start the debugger: " + e, e);
        }
    }
}
