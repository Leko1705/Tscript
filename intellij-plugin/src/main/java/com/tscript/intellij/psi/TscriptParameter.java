package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

/** A function/lambda parameter or a lambda closure ({@code function [closure](param) {...}}). */
public class TscriptParameter extends TscriptNamedElementImpl {

    public TscriptParameter(@NotNull ASTNode node) {
        super(node);
    }

    /** The type hint ({@code x: Integer}) or null. */
    public @Nullable TscriptTypeHint getTypeHint() {
        return TscriptTypeHint.of(this);
    }

    public boolean isClosure() {
        return getElementType() == TscriptElementTypes.CLOSURE;
    }

    public boolean isConstant() {
        return hasChild(TscriptTokenTypes.CONST);
    }

    public @Nullable PsiElement getDefaultValue() {
        for (PsiElement child = getLastChild(); child != null; child = child.getPrevSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }

    @Override
    public String getKindName() {
        return isClosure() ? "closure variable" : "parameter";
    }

    @Override
    public Icon getElementIcon() {
        return TscriptIcons.PARAMETER;
    }
}
