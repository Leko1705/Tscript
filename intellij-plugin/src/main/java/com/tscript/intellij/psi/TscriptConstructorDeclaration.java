package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class TscriptConstructorDeclaration extends TscriptPsiElement implements TscriptParametersOwner {

    public TscriptConstructorDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public @Nullable TscriptParameterList getParameterList() {
        return childOfType(TscriptParameterList.class);
    }

    @Override
    public @NotNull List<TscriptParameter> getParameters() {
        TscriptParameterList list = getParameterList();
        return list == null ? List.of() : list.getParameters();
    }

    public @Nullable TscriptBlock getBody() {
        return childOfType(TscriptBlock.class);
    }

    public @Nullable TscriptClassDeclaration getContainingClass() {
        return TscriptMember.getContainingClass(this);
    }
}
