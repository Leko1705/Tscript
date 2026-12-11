package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One name of a use directive: {@code a.b} (makes {@code a.b} accessible as {@code b}),
 * {@code a.b as c} or {@code namespace a} (makes all members of {@code a} accessible).
 */
public class TscriptUseItem extends TscriptPsiElement {

    public TscriptUseItem(@NotNull ASTNode node) {
        super(node);
    }

    public boolean isNamespace() {
        PsiElement first = getFirstChild();
        return first != null && first.getNode().getElementType() == TscriptTokenTypes.NAMESPACE;
    }

    /** The used name {@code a.b}. */
    public @Nullable TscriptReferenceExpression getUsedExpression() {
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptReferenceExpression ref) return ref;
        }
        return null;
    }

    /** The identifier after 'as', or null. */
    public @Nullable PsiElement getAliasElement() {
        List<PsiElement> identifiers = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptTokenTypes.IDENTIFIER) identifiers.add(child);
        }
        // 'as' and the alias are identifiers
        return identifiers.size() == 2 && "as".equals(identifiers.get(0).getText()) ? identifiers.get(1) : null;
    }

    /** The name under which the used declaration is accessible (null for namespaces). */
    public @Nullable String getImportedName() {
        if (isNamespace()) return null;
        PsiElement alias = getAliasElement();
        if (alias != null) return alias.getText();
        TscriptReferenceExpression used = getUsedExpression();
        return used == null ? null : used.getReferenceName();
    }

    /** The expression after 'from' of the use directive, or null. */
    public @Nullable PsiElement getFromExpression() {
        PsiElement statement = getParent();
        if (statement == null) return null;
        PsiElement first = statement.getFirstChild();
        if (first == null || first.getNode().getElementType() != TscriptTokenTypes.FROM) return null;
        for (PsiElement child = first.getNextSibling(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptUseItem) return null;
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }
}
