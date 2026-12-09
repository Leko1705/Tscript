package com.tscript.intellij.resolve;

import com.intellij.psi.PsiElement;
import org.jetbrains.annotations.NotNull;

/** Receives the declarations visible at some place. */
@FunctionalInterface
public interface TscriptScopeProcessor {

    /**
     * @param name        the name under which the declaration is visible
     * @param declaration a {@link com.tscript.intellij.psi.TscriptNamedElement} or an
     *                    {@link com.tscript.intellij.psi.TscriptImportSegment}
     * @return false to stop processing
     */
    boolean process(@NotNull String name, @NotNull PsiElement declaration);
}
