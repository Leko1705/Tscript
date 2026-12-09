package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.resolve.TscriptReference;
import com.tscript.intellij.resolve.TscriptResolveUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A plain name {@code x} or a member access {@code qualifier.x}. */
public class TscriptReferenceExpression extends TscriptPsiElement {

    public TscriptReferenceExpression(@NotNull ASTNode node) {
        super(node);
    }

    /** The expression before the dot, or null for unqualified references. */
    public @Nullable PsiElement getQualifier() {
        PsiElement first = getFirstChild();
        if (first != null && TscriptElementTypes.EXPRESSIONS.contains(first.getNode().getElementType())) return first;
        return null;
    }

    public @Nullable PsiElement getReferenceNameElement() {
        PsiElement last = getLastChild();
        while (last != null && last.getNode().getElementType() != TscriptTokenTypes.IDENTIFIER
                && last.getNode().getElementType() != TscriptTokenTypes.DOT) {
            last = last.getPrevSibling();
        }
        return last != null && last.getNode().getElementType() == TscriptTokenTypes.IDENTIFIER ? last : null;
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

    /** Resolves this reference and follows import statements to the imported declaration. */
    public @Nullable PsiElement resolveDeep() {
        PsiReference ref = getReference();
        return ref == null ? null : TscriptResolveUtil.followImports(ref.resolve());
    }
}
