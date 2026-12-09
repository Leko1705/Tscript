package com.tscript.intellij.parser;

import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lang.TscriptLanguage;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;

public class TscriptElementType extends IElementType {

    public TscriptElementType(@NotNull @NonNls String debugName) {
        super(debugName, TscriptLanguage.INSTANCE);
    }
}
