package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;

public class DispatchInternal extends AddressedInstruction {

    public DispatchInternal(int address) {
        super(address);
    }

    @Override
    public void write(InstructionWriter writer) {
        writer.writeDispatchInternal(this);
    }
}
