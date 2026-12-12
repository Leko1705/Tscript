package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.resolve.TscriptImportReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One name of an import path ({@code a}, {@code b} and {@code c} in {@code import a.b.c;}). */
public class TscriptImportSegment extends TscriptPsiElement implements com.intellij.psi.PsiNamedElement {

    public TscriptImportSegment(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public @NotNull String getName() {
        return getText();
    }

    @Override
    public PsiElement setName(@NotNull String name) throws IncorrectOperationException {
        getFirstChild().replace(TscriptElementFactory.createIdentifier(getProject(), name));
        return this;
    }

    public @Nullable TscriptImportStatement getImportStatement() {
        return PsiTreeUtil.getParentOfType(this, TscriptImportStatement.class);
    }

    /** The segments of the import path this segment belongs to (with the module of a from-import). */
    public @NotNull List<TscriptImportSegment> getPath() {
        TscriptImportStatement statement = getImportStatement();
        return statement == null ? List.of(this) : statement.getPathOf(this);
    }

    @Override
    public PsiReference getReference() {
        return new TscriptImportReference(this, TextRange.from(0, getTextLength()));
    }
}
