package com.tscript.intellij.debugger;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.xdebugger.frame.XCompositeNode;
import com.intellij.xdebugger.frame.XNamedValue;
import com.intellij.xdebugger.frame.XValueChildrenList;
import com.intellij.xdebugger.frame.XValueModifier;
import com.intellij.xdebugger.frame.XValueNode;
import com.intellij.xdebugger.frame.XValuePlace;
import com.intellij.xdebugger.frame.presentation.XNumericValuePresentation;
import com.intellij.xdebugger.frame.presentation.XRegularValuePresentation;
import com.intellij.xdebugger.frame.presentation.XStringValuePresentation;
import com.intellij.xdebugger.frame.presentation.XValuePresentation;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.EvaluationException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.List;

/** A variable, field, element or entry of the stopped program; its children are fetched on demand. */
public class TscriptValue extends XNamedValue {

    /** Where a value is stored, so it can be changed: a frame variable or a child of another value. */
    public record Owner(long threadId, int frameIndex, int parentId) {

        public static Owner frame(long threadId, int frameIndex) {
            return new Owner(threadId, frameIndex, 0);
        }

        public static Owner child(int parentId) {
            return new Owner(-1, -1, parentId);
        }

        public static Owner none() {
            return new Owner(-1, -1, 0);
        }

        boolean isFrame() {
            return frameIndex >= 0;
        }
    }

    private final DebugSession session;
    private final DebugSession.Variable variable;
    private final Owner owner;

    public TscriptValue(@NotNull DebugSession session, @NotNull DebugSession.Variable variable, @NotNull Owner owner) {
        super(variable.name());
        this.session = session;
        this.variable = variable;
        this.owner = owner;
    }

    public DebugSession.Variable getVariable() {
        return variable;
    }

    @Override
    public void computePresentation(@NotNull XValueNode node, @NotNull XValuePlace place) {
        DebugSession.Value value = variable.value();
        node.setPresentation(icon(variable.kind()), presentation(value), value.hasChildren());
    }

    static XValuePresentation presentation(DebugSession.Value value) {
        String type = value.type();
        String display = value.display();
        if ("String".equals(type) && display.length() >= 2 && display.startsWith("\"") && display.endsWith("\"")) {
            return new XStringValuePresentation(display.substring(1, display.length() - 1));
        }
        if ("Integer".equals(type) || "Real".equals(type)) {
            return new XNumericValuePresentation(display) {
                @Override
                public String getType() {
                    return type;
                }
            };
        }
        return new XRegularValuePresentation(display, type);
    }

    private static Icon icon(DebugSession.Variable.Kind kind) {
        return switch (kind) {
            case THIS -> AllIcons.Debugger.Value;
            case CLOSURE -> AllIcons.Nodes.Lambda;
            case LOCAL -> AllIcons.Nodes.Variable;
            case MODULE -> com.tscript.intellij.lang.TscriptIcons.MODULE;
            case GLOBAL -> AllIcons.Nodes.Gvariable;
            case FIELD -> AllIcons.Nodes.Field;
            case ELEMENT, ENTRY -> AllIcons.Debugger.Db_array;
        };
    }

    @Override
    public void computeChildren(@NotNull XCompositeNode node) {
        DebugSession.Value value = variable.value();
        if (!value.hasChildren()) {
            node.addChildren(XValueChildrenList.EMPTY, true);
            return;
        }
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                List<DebugSession.Variable> children = session.getChildren(value.id());
                XValueChildrenList list = new XValueChildrenList(children.size());
                for (DebugSession.Variable child : children) {
                    list.add(new TscriptValue(session, child, Owner.child(value.id())));
                }
                node.addChildren(list, true);
            }
            catch (RuntimeException e) {
                node.setErrorMessage(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        });
    }

    @Override
    public @Nullable XValueModifier getModifier() {
        boolean assignable = switch (variable.kind()) {
            case LOCAL, CLOSURE, GLOBAL -> owner.isFrame() || owner.parentId() != 0;
            case FIELD, ELEMENT -> owner.parentId() != 0;
            case THIS, MODULE, ENTRY -> false;
        };
        if (!assignable) return null;
        return new XValueModifier() {
            @Override
            public void setValue(@NotNull com.intellij.xdebugger.XExpression expression, @NotNull XModificationCallback callback) {
                String text = TscriptEvaluator.stripSemicolon(expression.getExpression());
                ApplicationManager.getApplication().executeOnPooledThread(() -> {
                    try {
                        if (owner.isFrame()) session.setVariable(owner.threadId(), owner.frameIndex(), variable.name(), text);
                        else session.setChild(owner.parentId(), variable.name(), text);
                        callback.valueModified();
                    }
                    catch (EvaluationException e) {
                        callback.errorOccurred(e.getMessage());
                    }
                    catch (RuntimeException e) {
                        callback.errorOccurred(e.getMessage() == null ? e.toString() : e.getMessage());
                    }
                });
            }

            @Override
            public @Nullable String getInitialValueEditorText() {
                return variable.value().display();
            }
        };
    }
}
