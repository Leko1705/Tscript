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
import com.intellij.xdebugger.XDebugSessionListener;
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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.BooleanSupplier;

/** Debugs programs through the IDE's debugger: runner, session, breakpoints and steps. */
public class TscriptDebugSessionTest extends BasePlatformTestCase {

    private XDebugSession session;
    private com.intellij.execution.ui.RunContentDescriptor descriptor;

    @Override
    protected void tearDown() throws Exception {
        try {
            if (session != null && !session.isStopped()) {
                session.stop();
                waitUntil(session::isStopped, 20_000);
            }
        }
        finally {
            if (descriptor != null) com.intellij.openapi.util.Disposer.dispose(descriptor);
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

        BlockingQueue<String> events = start(dir);
        assertEquals("paused", poll(events));
        assertEquals(4, session.getCurrentPosition().getLine());

        session.stepOver(false);
        assertEquals("paused", poll(events));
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
        assertEquals("stopped", poll(events));
    }

    private BlockingQueue<String> start(Path dir) throws Exception {
        RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject())
                .createConfiguration("debug", TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(dir.resolve("tscript.toml").toString());
        configuration.setWorkingDirectory(dir.toString());

        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        ExecutionEnvironment environment = ExecutionEnvironmentBuilder
                .create(getProject(), DefaultDebugExecutor.getDebugExecutorInstance(), configuration).build();
        environment.setCallback(started -> descriptor = started);
        environment.getRunner().execute(environment);
        waitUntil(() -> XDebuggerManager.getInstance(getProject()).getCurrentSession() != null && descriptor != null, 20_000);
        session = XDebuggerManager.getInstance(getProject()).getCurrentSession();
        session.addSessionListener(new XDebugSessionListener() {
            @Override
            public void sessionPaused() {
                events.add("paused");
            }

            @Override
            public void sessionStopped() {
                events.add("stopped");
            }
        });
        if (session.isSuspended()) events.add("paused");
        return events;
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
        waitUntil(frames::isDone, 20_000);
        return frames.join();
    }

    private static String poll(BlockingQueue<String> events) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 60_000;
        while (System.currentTimeMillis() < deadline) {
            UIUtil.dispatchAllInvocationEvents();
            String event = events.poll(50, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (event != null) return event;
        }
        fail("no debugger event");
        return null;
    }

    private static void waitUntil(BooleanSupplier condition, long millis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) fail("timeout");
            UIUtil.dispatchAllInvocationEvents();
            Thread.sleep(20);
        }
    }

}
