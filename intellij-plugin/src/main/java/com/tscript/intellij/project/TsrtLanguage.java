package com.tscript.intellij.project;

import com.intellij.lang.Language;

/** The language of Tscript project files ({@code *.tsrt}). */
public final class TsrtLanguage extends Language {

    public static final TsrtLanguage INSTANCE = new TsrtLanguage();

    private TsrtLanguage() {
        super("TscriptProject");
    }

    @Override
    public String getDisplayName() {
        return "Tscript Project";
    }
}
