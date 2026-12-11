package com.tscript.runtime.jit.comp.ir.nodes;

import com.tscript.runtime.jit.comp.ir.*;

/**
 * The complete object of a part of a class instance: the object of the most derived class
 * (see {@code BaseInterpreter#completeObject}). This is the value of 'this' (PUSH_OBJECT),
 * also in the code of a super class.
 * <p>
 * Fixed in the control flow, since the link from a part to its sub object is only set once
 * the super constructor returned.
 */
public class CompleteObject extends UnaryOp {

    public CompleteObject(IRValue object) {
        super(object);
    }

    @Override
    public boolean isFixed() {
        return true;
    }

    @Override
    public <P, R> R accept(IRValueVisitor<P, R> visitor, P p) {
        return visitor.visitCompleteObject(this, p);
    }
}
