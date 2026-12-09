package com.tscript.intellij.bytecode;

import com.intellij.openapi.fileTypes.LanguageFileType;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

public final class TscriptBytecodeFileType extends LanguageFileType {

    public static final TscriptBytecodeFileType INSTANCE = new TscriptBytecodeFileType();
    public static final String EXTENSION = "tscripti";

    private TscriptBytecodeFileType() {
        super(TscriptBytecodeLanguage.INSTANCE);
    }

    @Override
    public @NotNull String getName() {
        return "Tscript Bytecode";
    }

    @Override
    public @NotNull String getDescription() {
        return "Readable Tscript bytecode";
    }

    @Override
    public @NotNull String getDefaultExtension() {
        return EXTENSION;
    }

    @Override
    public Icon getIcon() {
        return TscriptIcons.FILE;
    }

    @Override
    public boolean isReadOnly() {
        return false;
    }
}
