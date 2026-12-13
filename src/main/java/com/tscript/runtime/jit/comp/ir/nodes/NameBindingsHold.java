package com.tscript.runtime.jit.comp.ir.nodes;

import com.tscript.runtime.jit.comp.ir.*;

/**
 * Checks that a name lookup (LOAD_NAME) resolved while tracing still finds the same place: no
 * names were added to the names of a module since then (see
 * {@link com.tscript.runtime.core.BaseInterpreter#nameBindingsVersion()}), and, if
 * {@link #checkFrameNames}, the frame the compiled code runs on has no names (imported by use
 * directives in the function). Fixed, so that it is checked where the name is looked up.
 */
public class NameBindingsHold extends IRValue {

    /** the version of the name bindings when the trace was recorded */
    public final int version;

    public final boolean checkFrameNames;

    public NameBindingsHold(int version, boolean checkFrameNames) {
        this.version = version;
        this.checkFrameNames = checkFrameNames;
    }

    @Override
    public boolean isFixed() {
        return true;
    }

    @Override
    public <P, R> R accept(IRValueVisitor<P, R> visitor, P p) {
        return visitor.visitNameBindingsHold(this, p);
    }

    @Override
    public String toString() {
        return name() + "#" + id + "(version " + version + (checkFrameNames ? ", no frame names" : "") + ")";
    }
}
