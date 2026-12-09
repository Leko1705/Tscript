package com.tscript.intellij.lexer;

import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lang.TscriptLanguage;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;

public class TscriptTokenType extends IElementType {

    public TscriptTokenType(@NotNull @NonNls String debugName) {
        super(debugName, TscriptLanguage.INSTANCE);
    }

    @Override
    public String toString() {
        return "TscriptTokenType." + super.toString();
    }
}
