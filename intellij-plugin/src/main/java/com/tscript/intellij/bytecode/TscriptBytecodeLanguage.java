package com.tscript.intellij.bytecode;

import com.intellij.lang.Language;

/** The readable bytecode that the compiler writes for 'inspection' ({@code *.tscripti}). */
public final class TscriptBytecodeLanguage extends Language {

    public static final TscriptBytecodeLanguage INSTANCE = new TscriptBytecodeLanguage();

    private TscriptBytecodeLanguage() {
        super("TscriptBytecode");
    }

    @Override
    public String getDisplayName() {
        return "Tscript Bytecode";
    }
}
