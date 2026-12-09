package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.navigation.ItemPresentation;
import com.intellij.openapi.util.Iconable;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.search.LocalSearchScope;
import com.intellij.psi.search.SearchScope;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

public abstract class TscriptNamedElementImpl extends TscriptPsiElement implements TscriptNamedElement {

    public TscriptNamedElementImpl(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public @Nullable PsiElement getNameIdentifier() {
        return findChildByType(TscriptTokenTypes.IDENTIFIER);
    }

    @Override
    public @Nullable String getName() {
        PsiElement id = getNameIdentifier();
        return id == null ? null : id.getText();
    }

    @Override
    public PsiElement setName(@NotNull String name) throws IncorrectOperationException {
        PsiElement id = getNameIdentifier();
        if (id == null) throw new IncorrectOperationException("Element has no name");
        id.replace(TscriptElementFactory.createIdentifier(getProject(), name));
        return this;
    }

    @Override
    public int getTextOffset() {
        PsiElement id = getNameIdentifier();
        return id != null ? id.getTextOffset() : super.getTextOffset();
    }

    @Override
    public @NotNull SearchScope getUseScope() {
        if (isLocal()) {
            PsiElement scope = TscriptPsiUtil.getLocalScopeOwner(this);
            if (scope != null) return new LocalSearchScope(scope);
        }
        return super.getUseScope();
    }

    /** True for declarations that are only visible in a function, block or lambda. */
    public boolean isLocal() {
        return TscriptPsiUtil.getLocalScopeOwner(this) != null;
    }

    public abstract Icon getElementIcon();

    @Override
    public @Nullable Icon getIcon(int flags) {
        return getElementIcon();
    }

    @Override
    public ItemPresentation getPresentation() {
        return new ItemPresentation() {
            @Override
            public @Nullable String getPresentableText() {
                return TscriptPsiUtil.getPresentableText(TscriptNamedElementImpl.this);
            }

            @Override
            public @Nullable String getLocationString() {
                PsiFile file = getContainingFile();
                TscriptTypeDeclaration owner = PsiTreeUtil.getParentOfType(TscriptNamedElementImpl.this, TscriptTypeDeclaration.class);
                String location = file == null ? null : file.getName();
                if (owner != null && owner != TscriptNamedElementImpl.this) {
                    location = owner.getName() + (location == null ? "" : " in " + location);
                }
                return location;
            }

            @Override
            public @Nullable Icon getIcon(boolean unused) {
                return TscriptNamedElementImpl.this.getIcon(Iconable.ICON_FLAG_VISIBILITY);
            }
        };
    }
}
