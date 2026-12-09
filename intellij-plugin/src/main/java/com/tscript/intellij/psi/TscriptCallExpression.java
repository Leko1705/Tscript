package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TscriptCallExpression extends TscriptPsiElement {

    public TscriptCallExpression(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getCallee() {
        PsiElement first = getFirstChild();
        return first != null && TscriptElementTypes.EXPRESSIONS.contains(first.getNode().getElementType()) ? first : null;
    }

    public @Nullable TscriptArgumentList getArgumentList() {
        return childOfType(TscriptArgumentList.class);
    }
}
