package com.tscript.intellij.psi;

public enum TscriptVisibility {
    PUBLIC, PROTECTED, PRIVATE;

    public String keyword() {
        return name().toLowerCase();
    }
}
