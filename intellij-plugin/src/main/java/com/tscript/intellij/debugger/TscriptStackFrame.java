package com.tscript.intellij.debugger;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.ColoredTextContainer;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.xdebugger.XDebuggerUtil;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator;
import com.intellij.xdebugger.frame.XCompositeNode;
import com.intellij.xdebugger.frame.XStackFrame;
import com.intellij.xdebugger.frame.XValueChildrenList;
import com.tscript.runtime.debugger.DebugSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A frame of a Tscript thread: its variables and an evaluator for its scope. */
public class TscriptStackFrame extends XStackFrame {

    private final DebugSession session;
    private final long threadId;
    private final DebugSession.FrameInfo info;

    public TscriptStackFrame(@NotNull DebugSession session,
                             long threadId, @NotNull DebugSession.FrameInfo info) {
        this.session = session;
        this.threadId = threadId;
        this.info = info;
    }

    public DebugSession.FrameInfo getInfo() {
        return info;
    }

    @Override
    public @Nullable Object getEqualityObject() {
        return threadId + ":" + info.index() + ":" + info.name();
    }

    @Override
    public @Nullable XSourcePosition getSourcePosition() {
        if (info.isNative() || info.sourceFile() == null || info.line() < 1) return null;
        VirtualFile file = LocalFileSystem.getInstance().findFileByPath(info.sourceFile().replace('\\', '/'));
        if (file == null) return null;
        return XDebuggerUtil.getInstance().createPosition(file, info.line() - 1);
    }

    @Override
    public void customizePresentation(@NotNull ColoredTextContainer component) {
        component.append(info.name(), SimpleTextAttributes.REGULAR_ATTRIBUTES);
        if (info.isNative()) {
            component.append(" (native)", SimpleTextAttributes.GRAYED_ATTRIBUTES);
            return;
        }
        String file = info.sourceFile() == null ? info.module() : new java.io.File(info.sourceFile()).getName();
        component.append(" " + file + ":" + info.line(), SimpleTextAttributes.GRAYED_ATTRIBUTES);
        if (info.module() != null) component.append(" (" + info.module() + ")", SimpleTextAttributes.GRAYED_ITALIC_ATTRIBUTES);
        setIcon(component);
    }

    private static void setIcon(ColoredTextContainer component) {
        component.setIcon(com.intellij.icons.AllIcons.Debugger.Frame);
    }

    @Override
    public @Nullable XDebuggerEvaluator getEvaluator() {
        return info.isNative() ? null : new TscriptEvaluator(session, threadId, info.index());
    }

    @Override
    public void computeChildren(@NotNull XCompositeNode node) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                List<DebugSession.Variable> variables = session.getVariables(threadId, info.index());
                XValueChildrenList children = new XValueChildrenList(variables.size());
                for (DebugSession.Variable variable : variables) {
                    children.add(new TscriptValue(session, variable, TscriptValue.Owner.frame(threadId, info.index())));
                }
                node.addChildren(children, true);
            }
            catch (RuntimeException e) {
                node.setErrorMessage(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        });
    }
}
