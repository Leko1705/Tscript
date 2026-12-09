package com.tscript.intellij.psi;

import com.intellij.psi.PsiElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Functions, constructors and lambdas. */
public interface TscriptParametersOwner extends PsiElement {

    @Nullable TscriptParameterList getParameterList();

    @NotNull List<TscriptParameter> getParameters();
}
