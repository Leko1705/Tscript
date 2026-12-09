package com.tscript.intellij.lang;

import com.intellij.openapi.fileTypes.LanguageFileType;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

public final class TscriptFileType extends LanguageFileType {

    public static final TscriptFileType INSTANCE = new TscriptFileType();
    public static final String EXTENSION = "tscript";

    private TscriptFileType() {
        super(TscriptLanguage.INSTANCE);
    }

    @Override
    public @NotNull String getName() {
        return "Tscript";
    }

    @Override
    public @NotNull String getDescription() {
        return "Tscript source file";
    }

    @Override
    public @NotNull String getDefaultExtension() {
        return EXTENSION;
    }

    @Override
    public Icon getIcon() {
        return TscriptIcons.FILE;
    }
}
