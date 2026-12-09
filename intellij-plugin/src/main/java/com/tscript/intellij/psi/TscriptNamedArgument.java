package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.resolve.TscriptNamedArgumentReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** {@code name = value} in an argument list. */
public class TscriptNamedArgument extends TscriptPsiElement {

    public TscriptNamedArgument(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getNameElement() {
        return findChildByType(TscriptTokenTypes.IDENTIFIER);
    }

    public @Nullable String getArgumentName() {
        PsiElement id = getNameElement();
        return id == null ? null : id.getText();
    }

    @Override
    public PsiReference getReference() {
        PsiElement id = getNameElement();
        if (id == null) return null;
        return new TscriptNamedArgumentReference(this, TextRange.from(id.getStartOffsetInParent(), id.getTextLength()));
    }
}
