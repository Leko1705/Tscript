package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;

public class Dup2 implements Instruction {

    @Override
    public void write(InstructionWriter writer) {
        writer.writeDup2(this);
    }
}
