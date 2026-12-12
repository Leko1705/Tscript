package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;

/** {@code ROT depth}: moves the element at the depth (0 is the top) of the stack to the top. */
public class Rot implements Instruction {

    public final int depth;

    public Rot(int depth) {
        if (depth < 1 || depth > 127) throw new IllegalArgumentException("depth " + depth);
        this.depth = depth;
    }

    @Override
    public void write(InstructionWriter writer) {
        writer.writeRot(this);
    }
}
