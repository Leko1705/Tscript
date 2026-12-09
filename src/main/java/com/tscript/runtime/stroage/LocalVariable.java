package com.tscript.runtime.stroage;

/**
 * Debug info: the local variable (or parameter) stored in slot {@code slot} of a function's
 * frame is named {@code name} while the instruction pointer is in {@code [start, end)}.
 */
public record LocalVariable(String name, int slot, int start, int end) {

    public boolean isVisibleAt(int ip) {
        return start <= ip && ip < end;
    }
}
