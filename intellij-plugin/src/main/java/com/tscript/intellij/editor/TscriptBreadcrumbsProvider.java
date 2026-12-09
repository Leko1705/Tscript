package com.tscript.intellij.editor;

import com.intellij.lang.Language;
import com.intellij.psi.PsiElement;
import com.intellij.ui.breadcrumbs.BreadcrumbsProvider;
import com.tscript.intellij.lang.TscriptLanguage;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

public class TscriptBreadcrumbsProvider implements BreadcrumbsProvider {

    @Override
    public Language[] getLanguages() {
        return new Language[]{TscriptLanguage.INSTANCE};
    }

    @Override
    public boolean acceptElement(@NotNull PsiElement element) {
        return element instanceof TscriptFunctionDeclaration || element instanceof TscriptTypeDeclaration
                || element instanceof TscriptConstructorDeclaration || element instanceof TscriptLambdaExpression;
    }

    @Override
    public @NotNull String getElementInfo(@NotNull PsiElement element) {
        if (element instanceof TscriptConstructorDeclaration) return "constructor";
        if (element instanceof TscriptLambdaExpression) return "function(...)";
        if (element instanceof TscriptNamedElement named) {
            String text = TscriptPsiUtil.getPresentableText(named);
            return text == null ? "" : text;
        }
        return "";
    }

    @Override
    public @Nullable Icon getElementIcon(@NotNull PsiElement element) {
        if (element instanceof TscriptNamedElementImpl named) return named.getElementIcon();
        return null;
    }
}
