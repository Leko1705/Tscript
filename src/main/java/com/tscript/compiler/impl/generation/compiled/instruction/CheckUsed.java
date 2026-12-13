package com.tscript.compiler.impl.generation.compiled.instruction;

import com.tscript.compiler.impl.generation.writers.InstructionWriter;

/**
 * Checks that a use directive on the top level of a module or in a namespace was executed: its
 * flag (the global at {@link #flagAddress}) is not null. Reports that the name (the constant at
 * {@link #address}) can not be found otherwise.
 */
public class CheckUsed extends AddressedInstruction {

    public final int flagAddress;

    public CheckUsed(int flagAddress, int nameAddress) {
        super(nameAddress);
        this.flagAddress = flagAddress;
    }

    @Override
    public void write(InstructionWriter writer) {
        writer.writeCheckUsed(this);
    }
}
