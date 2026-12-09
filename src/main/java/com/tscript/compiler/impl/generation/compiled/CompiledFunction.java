package com.tscript.compiler.impl.generation.compiled;

import com.tscript.compiler.impl.generation.compiled.instruction.Instruction;

import java.util.List;

public interface CompiledFunction extends CompiledUnit {

    int getIndex();

    String getName();

    List<Parameter> getParameters();

    int getStackSize();

    int getRegisterAmount();

    List<Instruction> getInstructions();

    /** Debug info: the names of the local variables and where they are visible. */
    List<LocalVariable> getLocalVariables();

    /**
     * A local variable (or parameter) stored in slot {@code slot}, visible while the
     * instruction pointer is in {@code [start, end)}. Slots of variables of sibling
     * blocks are reused, so a slot can have several entries with distinct ranges.
     */
    record LocalVariable(String name, int slot, int start, int end) {}



    class Parameter {

        public static Parameter of(String name, int defaultValueRef){
            return new Parameter(name, defaultValueRef);
        }

        public static Parameter of(String name){
            return new Parameter(name);
        }

        public final String name;
        public final int defaultValueRef;

        private Parameter(String name, int defaultValueRef) {
            this.name = name;
            this.defaultValueRef = defaultValueRef;
        }

        private Parameter(String name) {
            this(name, -1);
        }
    }

}
