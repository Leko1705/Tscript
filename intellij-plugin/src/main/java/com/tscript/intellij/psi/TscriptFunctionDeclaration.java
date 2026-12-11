package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.List;

public class TscriptFunctionDeclaration extends TscriptNamedElementImpl implements TscriptParametersOwner {

    public TscriptFunctionDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    /** The type hint of the result ({@code function f(): Integer}) or null. */
    public @Nullable TscriptTypeHint getReturnTypeHint() {
        return TscriptTypeHint.of(this);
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

    /** {@code operator function __str__()}. */
    public boolean isOperator() {
        return hasChild(TscriptTokenTypes.OPERATOR);
    }

    public boolean isNative() {
        return hasChild(TscriptTokenTypes.NATIVE);
    }

    public boolean isAbstract() {
        return hasChild(TscriptTokenTypes.ABSTRACT);
    }

    public boolean isStatic() {
        return TscriptMember.isStatic(this);
    }

    public boolean isOverridden() {
        return hasChild(TscriptTokenTypes.OVERRIDDEN);
    }

    public boolean isMethod() {
        return TscriptMember.getContainingType(this) instanceof TscriptClassDeclaration;
    }

    @Override
    public String getKindName() {
        return isMethod() ? "method" : "function";
    }

    @Override
    public Icon getElementIcon() {
        if (isAbstract()) return TscriptIcons.ABSTRACT_METHOD;
        return isMethod() ? TscriptIcons.METHOD : TscriptIcons.FUNCTION;
    }
}
