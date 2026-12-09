package com.tscript.intellij.lang;

import com.intellij.lang.Language;

public final class TscriptLanguage extends Language {

    public static final TscriptLanguage INSTANCE = new TscriptLanguage();

    private TscriptLanguage() {
        super("Tscript");
    }

    @Override
    public String getDisplayName() {
        return "Tscript";
    }

    @Override
    public boolean isCaseSensitive() {
        return true;
    }
}
