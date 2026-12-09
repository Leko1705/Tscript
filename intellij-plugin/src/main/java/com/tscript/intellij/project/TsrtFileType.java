package com.tscript.intellij.project;

import com.intellij.openapi.fileTypes.LanguageFileType;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

public final class TsrtFileType extends LanguageFileType {

    public static final TsrtFileType INSTANCE = new TsrtFileType();
    public static final String EXTENSION = "tsrt";

    private TsrtFileType() {
        super(TsrtLanguage.INSTANCE);
    }

    @Override
    public @NotNull String getName() {
        return "Tscript Project";
    }

    @Override
    public @NotNull String getDescription() {
        return "Tscript project file";
    }

    @Override
    public @NotNull String getDefaultExtension() {
        return EXTENSION;
    }

    @Override
    public Icon getIcon() {
        return TscriptIcons.PROJECT_FILE;
    }
}
