package com.tscript.intellij.psi;

import com.intellij.extapi.psi.ASTWrapperPsiElement;
import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Base class of all Tscript PSI elements. */
public class TscriptPsiElement extends ASTWrapperPsiElement {

    public TscriptPsiElement(@NotNull ASTNode node) {
        super(node);
    }

    public IElementType getElementType() {
        return getNode().getElementType();
    }

    public @Nullable PsiElement findChildByType(@NotNull IElementType type) {
        ASTNode child = getNode().findChildByType(type);
        return child == null ? null : child.getPsi();
    }

    public @Nullable PsiElement findChildByType(@NotNull TokenSet types) {
        ASTNode child = getNode().findChildByType(types);
        return child == null ? null : child.getPsi();
    }

    public boolean hasChild(@NotNull IElementType type) {
        return getNode().findChildByType(type) != null;
    }

    public <T extends PsiElement> @NotNull List<T> childrenOfType(@NotNull Class<T> type) {
        List<T> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (type.isInstance(child)) result.add(type.cast(child));
        }
        return result;
    }

    public <T extends PsiElement> @Nullable T childOfType(@NotNull Class<T> type) {
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (type.isInstance(child)) return type.cast(child);
        }
        return null;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "(" + getElementType() + ")";
    }
}
