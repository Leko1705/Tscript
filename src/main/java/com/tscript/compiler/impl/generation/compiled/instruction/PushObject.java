package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;

/** The value of the expression 'this': the complete object (also in the code of super classes). */
public class PushObject implements Instruction {

    @Override
    public void write(InstructionWriter writer) {
        writer.writePushObject(this);
    }
}
