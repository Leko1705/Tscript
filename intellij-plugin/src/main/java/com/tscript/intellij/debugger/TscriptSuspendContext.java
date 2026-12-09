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
            TscriptExecutionStack stack = new TscriptExecutionStack(session, thread, session.getFrames(thread.id()));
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
