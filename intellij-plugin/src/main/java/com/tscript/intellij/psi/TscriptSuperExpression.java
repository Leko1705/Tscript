package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.resolve.TscriptReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** {@code super.member} */
public class TscriptSuperExpression extends TscriptPsiElement {

    public TscriptSuperExpression(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getReferenceNameElement() {
        return findChildByType(TscriptTokenTypes.IDENTIFIER);
    }

    public @Nullable String getReferenceName() {
        PsiElement id = getReferenceNameElement();
        return id == null ? null : id.getText();
    }

    @Override
    public PsiReference getReference() {
        PsiElement id = getReferenceNameElement();
        if (id == null) return null;
        return new TscriptReference(this, TextRange.from(id.getStartOffsetInParent(), id.getTextLength()));
    }
}
