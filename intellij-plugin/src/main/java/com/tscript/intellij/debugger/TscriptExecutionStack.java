package com.tscript.intellij.debugger;

import com.intellij.icons.AllIcons;
import com.intellij.xdebugger.frame.XExecutionStack;
import com.intellij.xdebugger.frame.XStackFrame;
import com.tscript.runtime.debugger.DebugSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The frames of a Tscript thread. */
public class TscriptExecutionStack extends XExecutionStack {

    private final List<TscriptStackFrame> frames;

    public TscriptExecutionStack(@NotNull DebugSession session,
                                 @NotNull DebugSession.ThreadInfo thread, @NotNull List<DebugSession.FrameInfo> frames) {
        super(thread.name(), thread.stopped() ? AllIcons.Debugger.ThreadCurrent : AllIcons.Debugger.ThreadSuspended);
        this.frames = frames.stream()
                .map(frame -> new TscriptStackFrame(session, thread.id(), frame))
                .toList();
    }

    @Override
    public @Nullable XStackFrame getTopFrame() {
        // natives (e.g. 'error') are on top when an error stopped the program: show the Tscript code
        for (TscriptStackFrame frame : frames) {
            if (!frame.getInfo().isNative()) return frame;
        }
        return frames.isEmpty() ? null : frames.get(0);
    }

    @Override
    public void computeStackFrames(int firstFrameIndex, @NotNull XStackFrameContainer container) {
        List<TscriptStackFrame> remaining = firstFrameIndex >= frames.size()
                ? List.of() : frames.subList(firstFrameIndex, frames.size());
        container.addStackFrames(remaining, true);
    }
}
