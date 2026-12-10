package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;
import com.tscript.compiler.impl.utils.Visibility;

/**
 * {@code EXTEND name flags}: adds the member {@code name} (a pool address) with the value on top
 * of the stack to the object below it. The flags byte encodes the visibility of the new member
 * (1 = public, 2 = protected, 4 = private) and whether it is mutable (8).
 */
public class Extend extends AddressedInstruction {

    public final Visibility visibility;
    public final boolean mutable;

    public Extend(int address, Visibility visibility, boolean mutable) {
        super(address);
        this.visibility = visibility;
        this.mutable = mutable;
    }

    /** A private, mutable member (e.g. a closure of a lambda). */
    public Extend(int address) {
        this(address, Visibility.PRIVATE, true);
    }

    public int flags() {
        int flags = switch (visibility) {
            case PUBLIC -> 1;
            case PROTECTED -> 2;
            case PRIVATE -> 4;
        };
        if (mutable) flags |= 8;
        return flags;
    }

    @Override
    public void write(InstructionWriter writer) {
        writer.writePutClosure(this);
    }
}
