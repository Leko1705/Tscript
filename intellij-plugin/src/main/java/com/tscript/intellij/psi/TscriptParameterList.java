package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class TscriptParameterList extends TscriptPsiElement {

    public TscriptParameterList(@NotNull ASTNode node) {
        super(node);
    }

    public @NotNull List<TscriptParameter> getParameters() {
        return childrenOfType(TscriptParameter.class);
    }
}
