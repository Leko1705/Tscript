package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class TscriptLambdaExpression extends TscriptPsiElement implements TscriptParametersOwner {

    public TscriptLambdaExpression(@NotNull ASTNode node) {
        super(node);
    }

    /** The type hint of the result ({@code function f(): Integer}) or null. */
    public @Nullable TscriptTypeHint getReturnTypeHint() {
        return TscriptTypeHint.of(this);
    }

    @Override
    public @Nullable TscriptParameterList getParameterList() {
        for (TscriptParameterList list : childrenOfType(TscriptParameterList.class)) {
            if (list.getElementType() == TscriptElementTypes.PARAMETER_LIST) return list;
        }
        return null;
    }

    public @Nullable TscriptParameterList getClosureList() {
        for (TscriptParameterList list : childrenOfType(TscriptParameterList.class)) {
            if (list.getElementType() == TscriptElementTypes.CLOSURE_LIST) return list;
        }
        return null;
    }

    @Override
    public @NotNull List<TscriptParameter> getParameters() {
        TscriptParameterList list = getParameterList();
        return list == null ? List.of() : list.getParameters();
    }

    public @NotNull List<TscriptParameter> getClosures() {
        TscriptParameterList list = getClosureList();
        return list == null ? List.of() : list.getParameters();
    }

    public @Nullable TscriptBlock getBody() {
        return childOfType(TscriptBlock.class);
    }
}
