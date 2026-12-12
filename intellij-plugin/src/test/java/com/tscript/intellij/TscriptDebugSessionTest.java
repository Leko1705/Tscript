package com.tscript.intellij;

import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.execution.runners.ExecutionEnvironmentBuilder;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.util.ui.UIUtil;
import com.intellij.xdebugger.XDebugSession;
import com.intellij.xdebugger.XDebuggerManager;
import com.intellij.openapi.application.WriteAction;
import com.intellij.xdebugger.frame.XStackFrame;
import com.tscript.intellij.debugger.TscriptLineBreakpointType;
import com.intellij.xdebugger.breakpoints.XLineBreakpointType;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.frame.XExecutionStack;
import com.intellij.xdebugger.frame.XSuspendContext;
import com.tscript.intellij.run.TscriptRunConfiguration;
import com.tscript.intellij.run.TscriptRunConfigurationType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Debugs programs through the IDE's debugger: runner, session, breakpoints and steps. */
public class TscriptDebugSessionTest extends BasePlatformTestCase {

    private XDebugSession session;
    private com.intellij.execution.ui.RunContentDescriptor descriptor;

    @Override
    protected void tearDown() throws Exception {
        try {
            if (session != null && !session.isStopped()) {
                session.stop();
                waitUntil(session::isStopped, 20_000, () -> "the session did not stop");
            }
        }
        finally {
            if (descriptor != null) com.intellij.openapi.util.Disposer.dispose(descriptor);
            // the light project is shared by the tests: leave no breakpoints behind
            var breakpoints = XDebuggerManager.getInstance(getProject()).getBreakpointManager();
            WriteAction.runAndWait(() -> {
                for (var breakpoint : breakpoints.getAllBreakpoints()) {
                    if (breakpoint.getType() instanceof TscriptLineBreakpointType) breakpoints.removeBreakpoint(breakpoint);
                }
            });
            super.tearDown();
        }
    }

    public void testStepOverACreatedThread() throws Exception {
        Path tdk = TscriptTestUtil.repositoryRoot().toPath().resolve("tdk");
        Path dir = Files.createTempDirectory("tscript-debug-session");
        Files.createDirectories(dir.resolve("src"));
        Files.writeString(dir.resolve("src/test.tscript"), """
                module test;

                import std.Thread;

                var x = Thread(function(){});
                var z = 4;
                """);
        Files.writeString(dir.resolve("tscript.toml"), "[dependencies]\ntdk = { path = \"" + tdk.toString().replace("\\", "/") + "\" }\n\n[run]\nmain = \"test\"\n");

        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(dir.resolve("src/test.tscript"));
        assertNotNull(file);
        WriteAction.runAndWait(() -> XDebuggerManager.getInstance(getProject()).getBreakpointManager().addLineBreakpoint(
                XLineBreakpointType.EXTENSION_POINT_NAME.findExtension(TscriptLineBreakpointType.class), file.getUrl(), 4, null));

        start(dir);
        awaitPausedAt(4);

        session.stepOver(false);
        awaitPausedAt(5);
        XSourcePosition position = session.getCurrentPosition();
        assertNotNull(position);
        assertEquals(5, position.getLine());

        XSuspendContext context = session.getSuspendContext();
        // the created thread is not started: it has no frames to show
        assertEquals(1, context.getExecutionStacks().length);
        for (XExecutionStack stack : context.getExecutionStacks()) {
            collectFrames(stack);
        }

        session.resume();
        waitUntil(session::isStopped, 60_000, () -> "the program did not end after resume");
    }

    /**
     * Waits until the session is paused at the line (0-based). Waits for the state of the session, not for its
     * events, which are only seen once a listener is added after the start and can arrive late or twice.
     */
    private void awaitPausedAt(int line) throws InterruptedException {
        waitUntil(() -> {
            if (!session.isSuspended() || session.getSuspendContext() == null) return false;
            XSourcePosition position = session.getCurrentPosition();
            return position != null && position.getLine() == line;
        }, 60_000, () -> {
            XSourcePosition position = session.getCurrentPosition();
            return "not paused at line " + line + ": suspended=" + session.isSuspended() + ", stopped=" + session.isStopped()
                    + ", line=" + (position == null ? "none" : position.getLine());
        });
    }

    private void start(Path dir) throws Exception {
        RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject())
                .createConfiguration("debug", TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(dir.resolve("tscript.toml").toString());
        configuration.setWorkingDirectory(dir.toString());

        ExecutionEnvironment environment = ExecutionEnvironmentBuilder
                .create(getProject(), DefaultDebugExecutor.getDebugExecutorInstance(), configuration).build();
        environment.setCallback(started -> descriptor = started);
        environment.getRunner().execute(environment);
        // the session of this run (not whichever session is current)
        waitUntil(() -> (session = sessionOf(descriptor)) != null, 60_000, () -> "the debug session did not start");
    }

    private XDebugSession sessionOf(com.intellij.execution.ui.RunContentDescriptor started) {
        if (started == null) return null;
        for (XDebugSession candidate : XDebuggerManager.getInstance(getProject()).getDebugSessions()) {
            if (candidate.getRunContentDescriptor() == started) return candidate;
        }
        return null;
    }

    /** The frames of a stack, as the Frames view asks for them. */
    private static java.util.List<XStackFrame> collectFrames(XExecutionStack stack) throws InterruptedException {
        java.util.concurrent.CompletableFuture<java.util.List<XStackFrame>> frames = new java.util.concurrent.CompletableFuture<>();
        java.util.List<XStackFrame> all = new java.util.ArrayList<>();
        stack.computeStackFrames(0, new XExecutionStack.XStackFrameContainer() {
            @Override
            public void addStackFrames(@org.jetbrains.annotations.NotNull java.util.List<? extends XStackFrame> stackFrames, boolean last) {
                all.addAll(stackFrames);
                if (last) frames.complete(all);
            }

            @Override
            public void errorOccurred(@org.jetbrains.annotations.NotNull String errorMessage) {
                frames.completeExceptionally(new AssertionError(errorMessage));
            }
        });
        waitUntil(frames::isDone, 20_000, () -> "the frames were not computed");
        return frames.join();
    }

    private static void waitUntil(BooleanSupplier condition, long millis, Supplier<String> message) throws InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) fail("timeout: " + message.get());
            UIUtil.dispatchAllInvocationEvents();
            Thread.sleep(20);
        }
    }

}
