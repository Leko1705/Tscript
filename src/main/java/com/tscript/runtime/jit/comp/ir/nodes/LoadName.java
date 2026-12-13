package com.tscript.runtime.jit.comp.ir.nodes;

import com.tscript.runtime.jit.comp.ir.*;

/**
 * Looks a name up at runtime like LOAD_NAME in the interpreter (see
 * {@link com.tscript.runtime.core.BaseInterpreter#lookupName}). Used where the tracer could not
 * resolve the name to a fixed place (e.g. the frame has names imported by a use directive).
 * The input is the owner of the function the name is looked up in.
 */
public class LoadName extends UnaryOp {

    public final String name;

    /** ObjectCache id of the module of the function */
    public final int moduleId;

    /**
     * true if the name is looked up in the frame the compiled code runs on (which may have names
     * imported by use directives), false for an inlined function (whose frame has no names)
     */
    public final boolean rootFrame;

    public LoadName(IRValue owner, String name, int moduleId, boolean rootFrame) {
        super(owner);
        this.name = name;
        this.moduleId = moduleId;
        this.rootFrame = rootFrame;
    }

    public IRValue getOwner() {
        return getValue();
    }

    @Override
    public boolean isFixed() {
        return true;
    }

    @Override
    protected String name() {
        return "LoadName[" + name + "]";
    }

    @Override
    public <P, R> R accept(IRValueVisitor<P, R> visitor, P p) {
        return visitor.visitLoadName(this, p);
    }
}
