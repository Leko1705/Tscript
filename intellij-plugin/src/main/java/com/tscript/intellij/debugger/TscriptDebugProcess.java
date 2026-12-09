package com.tscript.intellij.debugger;

import com.intellij.execution.ExecutionResult;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.execution.ui.ExecutionConsole;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.ui.MessageType;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.xdebugger.XDebugProcess;
import com.intellij.xdebugger.XDebugSession;
import com.intellij.xdebugger.XExpression;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.breakpoints.XBreakpointHandler;
import com.intellij.xdebugger.breakpoints.XBreakpointProperties;
import com.intellij.xdebugger.breakpoints.XLineBreakpoint;
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider;
import com.intellij.xdebugger.frame.XSuspendContext;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.StopEvent;
import com.tscript.runtime.debugger.remote.DebugClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Debugs a Tscript program running in another process: connects a {@link DebugClient} to
 * it, sends the breakpoints and continues it; shows its stops in the debugger.
 */
public class TscriptDebugProcess extends XDebugProcess implements Debugger {

    private static final Logger LOG = Logger.getInstance(TscriptDebugProcess.class);

    private static final long CONNECT_TIMEOUT_MILLIS = 60_000;

    private final ExecutionResult executionResult;
    private final int port;
    private volatile DebugClient client;

    /** the IDE's breakpoints by their runtime equivalents */
    private final Map<BreakPoint, XLineBreakpoint<?>> breakpoints = new ConcurrentHashMap<>();
    /** a breakpoint of 'Run to Cursor', removed at the next stop */
    private volatile BreakPoint runToPosition;

    @SuppressWarnings("rawtypes")
    private final XBreakpointHandler<XLineBreakpoint<XBreakpointProperties>> breakpointHandler =
            new XBreakpointHandler<>(TscriptLineBreakpointType.class) {
                @Override
                public void registerBreakpoint(@NotNull XLineBreakpoint<XBreakpointProperties> breakpoint) {
                    BreakPoint runtime = toRuntime(breakpoint);
                    if (runtime == null) return;
                    breakpoints.put(runtime, breakpoint);
                    DebugClient c = client;
                    if (c != null) send(() -> c.addBreakPoint(runtime));
                }

                @Override
                public void unregisterBreakpoint(@NotNull XLineBreakpoint<XBreakpointProperties> breakpoint, boolean temporary) {
                    BreakPoint runtime = toRuntime(breakpoint);
                    if (runtime == null) return;
                    breakpoints.remove(runtime);
                    DebugClient c = client;
                    if (c != null) send(() -> c.removeBreakPoint(runtime));
                }
            };

    public TscriptDebugProcess(@NotNull XDebugSession session, @NotNull ExecutionResult executionResult, int port) {
        super(session);
        this.executionResult = executionResult;
        this.port = port;
        session.setPauseActionSupported(true);
    }

    /** The connection to the program, {@code null} until it is connected. */
    public @Nullable DebugClient getClient() {
        return client;
    }

    /** the runtime breakpoint of an IDE breakpoint: located by the path of its file */
    static @Nullable BreakPoint toRuntime(@NotNull XLineBreakpoint<?> breakpoint) {
        XSourcePosition position = breakpoint.getSourcePosition();
        if (position == null) return null;
        XExpression condition = breakpoint.getConditionExpression();
        return BreakPoint.of(position.getFile().getPath(), position.getLine() + 1,
                condition == null ? null : condition.getExpression());
    }

    @Override
    public void sessionInitialized() {
        ApplicationManager.getApplication().executeOnPooledThread(this::connect);
    }

    private void connect() {
        long deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MILLIS;
        ProcessHandler process = executionResult.getProcessHandler();
        while (client == null) {
            if (process.isProcessTerminated() || process.isProcessTerminating()) return;
            try {
                client = DebugClient.connect(port, 500, this);
            }
            catch (IOException e) {
                if (System.currentTimeMillis() > deadline) {
                    getSession().reportError("Can not connect to the Tscript program on port " + port + ": " + e.getMessage());
                    getSession().stop();
                    return;
                }
            }
        }
        try {
            for (BreakPoint breakPoint : breakpoints.keySet()) client.addBreakPoint(breakPoint);
            client.setStopOnUncaughtErrors(true);
            client.run();
        }
        catch (IllegalStateException e) {
            // the program ended already
        }
    }

    /** Whether the connection to the program is closed: requests fail because it ended. */
    private boolean ended() {
        DebugClient c = client;
        return c == null || c.isClosed() || executionResult.getProcessHandler().isProcessTerminated();
    }

    private void send(Runnable request) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                request.run();
            }
            catch (RuntimeException e) {
                if (ended()) return;
                LOG.warn("Debugger request failed", e);
                getSession().reportError("Debugger request failed: " + e);
            }
        });
    }

    // ------------------------------------------------------------------ events of the program

    @Override
    public void onStop(StopEvent event, DebugSession session) {
        try {
            showStop(event, session);
        }
        catch (RuntimeException e) {
            if (ended()) return;
            LOG.warn("Can not show the stop of the Tscript program: " + event, e);
            getSession().reportError("Can not show where the program stopped: " + e);
            getSession().positionReached(new TscriptSuspendContext(event));
        }
    }

    private void showStop(StopEvent event, DebugSession session) {
        BreakPoint temporary = runToPosition;
        if (temporary != null) {
            runToPosition = null;
            if (!breakpoints.containsKey(temporary)) session.removeBreakPoint(temporary);
        }

        TscriptSuspendContext context;
        try {
            context = new TscriptSuspendContext(session, event);
        }
        catch (IllegalStateException e) {
            if (ended()) return;
            throw e;
        }

        if (event.reason() == StopEvent.Reason.BREAKPOINT) {
            XLineBreakpoint<?> breakpoint = findBreakpoint(event);
            if (breakpoint != null) {
                if (!getSession().breakpointReached(breakpoint, null, context)) session.resume();
                return;
            }
        }
        if (event.reason() == StopEvent.Reason.ERROR) {
            getSession().reportMessage("Uncaught error: " + event.error(), MessageType.ERROR);
        }
        getSession().positionReached(context);
    }

    private @Nullable XLineBreakpoint<?> findBreakpoint(StopEvent event) {
        if (event.sourceFile() == null) return null;
        Path source = normalize(event.sourceFile());
        for (Map.Entry<BreakPoint, XLineBreakpoint<?>> entry : breakpoints.entrySet()) {
            if (entry.getKey().line == event.line() && source.equals(normalize(entry.getKey().location))) return entry.getValue();
        }
        return null;
    }

    private static Path normalize(String path) {
        return Path.of(path).toAbsolutePath().normalize();
    }

    @Override
    public void onExit(int exitCode) {
        // the process handler ends the session
    }

    // ------------------------------------------------------------------ actions

    private long threadOf(@Nullable XSuspendContext context) {
        if (context instanceof TscriptSuspendContext tscript) return tscript.getThreadId();
        return -1;
    }

    @Override
    public void resume(@Nullable XSuspendContext context) {
        DebugClient c = client;
        if (c != null) send(c::resume);
    }

    @Override
    public void startStepOver(@Nullable XSuspendContext context) {
        DebugClient c = client;
        if (c != null) send(() -> c.stepOver(threadOf(context)));
    }

    @Override
    public void startStepInto(@Nullable XSuspendContext context) {
        DebugClient c = client;
        if (c != null) send(() -> c.stepInto(threadOf(context)));
    }

    @Override
    public void startStepOut(@Nullable XSuspendContext context) {
        DebugClient c = client;
        if (c != null) send(() -> c.stepOut(threadOf(context)));
    }

    @Override
    public void startPausing() {
        DebugClient c = client;
        if (c != null) send(c::pause);
    }

    @Override
    public void runToPosition(@NotNull XSourcePosition position, @Nullable XSuspendContext context) {
        DebugClient c = client;
        if (c == null) return;
        VirtualFile file = position.getFile();
        BreakPoint target = BreakPoint.of(file.getPath(), position.getLine() + 1);
        send(() -> {
            if (!breakpoints.containsKey(target)) {
                runToPosition = target;
                c.addBreakPoint(target);
            }
            c.resume();
        });
    }

    @Override
    public void stop() {
        DebugClient c = client;
        if (c == null) return;
        try {
            c.terminate();
            c.close();
        }
        catch (IOException | IllegalStateException ignored) {
            // ended already
        }
    }

    // ------------------------------------------------------------------ setup

    @Override
    public XBreakpointHandler<?> @NotNull [] getBreakpointHandlers() {
        return new XBreakpointHandler<?>[]{breakpointHandler};
    }

    @Override
    public @NotNull XDebuggerEditorsProvider getEditorsProvider() {
        return TscriptDebuggerEditorsProvider.INSTANCE;
    }

    @Override
    protected @Nullable ProcessHandler doGetProcessHandler() {
        return executionResult.getProcessHandler();
    }

    @Override
    public @NotNull ExecutionConsole createConsole() {
        return executionResult.getExecutionConsole();
    }
}
