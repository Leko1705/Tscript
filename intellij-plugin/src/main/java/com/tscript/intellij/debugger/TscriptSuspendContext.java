package com.tscript.intellij.debugger;

import com.intellij.xdebugger.frame.XExecutionStack;
import com.intellij.xdebugger.frame.XSuspendContext;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.StopEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A stop of the program: one execution stack per thread. The threads and their frames are
 * fetched when the context is created (off the UI thread); variables are fetched on demand.
 */
public class TscriptSuspendContext extends XSuspendContext {

    private final long threadId;
    private final TscriptExecutionStack active;
    private final List<TscriptExecutionStack> stacks = new ArrayList<>();

    public TscriptSuspendContext(@NotNull DebugSession session, @NotNull StopEvent event) {
        this.threadId = event.threadId();
        TscriptExecutionStack active = null;
        for (DebugSession.ThreadInfo thread : session.getThreads()) {
            List<DebugSession.FrameInfo> frames = session.getFrames(thread.id());
            // threads that were created but not started (or have ended) have nothing to show
            if (frames.isEmpty() && thread.id() != event.threadId()) continue;
            TscriptExecutionStack stack = new TscriptExecutionStack(session, thread, frames);
            if (thread.id() == event.threadId()) {
                active = stack;
                stacks.add(0, stack);
            }
            else {
                stacks.add(stack);
            }
        }
        this.active = active;
    }

    /** A stop without threads and frames, for when they can not be read: the program can still be continued. */
    public TscriptSuspendContext(@NotNull StopEvent event) {
        this.threadId = event.threadId();
        this.active = null;
    }

    /** the thread that stopped */
    public long getThreadId() {
        return threadId;
    }

    @Override
    public @Nullable XExecutionStack getActiveExecutionStack() {
        return active;
    }

    @Override
    public XExecutionStack @NotNull [] getExecutionStacks() {
        return stacks.toArray(XExecutionStack[]::new);
    }
}
