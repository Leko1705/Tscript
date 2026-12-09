package com.tscript.intellij.completion;

import com.intellij.lang.parameterInfo.*;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptArgumentList;
import com.tscript.intellij.psi.TscriptParameter;
import com.tscript.intellij.psi.TscriptPsiUtil;
import com.tscript.intellij.resolve.TscriptCallUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class TscriptParameterInfoHandler implements ParameterInfoHandler<TscriptArgumentList, PsiElement> {

    @Override
    public @Nullable TscriptArgumentList findElementForParameterInfo(@NotNull CreateParameterInfoContext context) {
        TscriptArgumentList list = findList(context.getFile(), context.getOffset());
        if (list == null) return null;
        PsiElement called = TscriptCallUtil.resolveCalledFunction(list);
        if (called == null) return null;
        context.setItemsToShow(new Object[]{called});
        return list;
    }

    @Override
    public void showParameterInfo(@NotNull TscriptArgumentList element, @NotNull CreateParameterInfoContext context) {
        context.showHint(element, element.getTextRange().getStartOffset(), this);
    }

    @Override
    public @Nullable TscriptArgumentList findElementForUpdatingParameterInfo(@NotNull UpdateParameterInfoContext context) {
        return findList(context.getFile(), context.getOffset());
    }

    @Override
    public void updateParameterInfo(@NotNull TscriptArgumentList list, @NotNull UpdateParameterInfoContext context) {
        context.setCurrentParameter(ParameterInfoUtils.getCurrentParameterIndex(list.getNode(), context.getOffset(), TscriptTokenTypes.COMMA));
    }

    @Override
    public void updateUI(PsiElement called, @NotNull ParameterInfoUIContext context) {
        if (called == null || !called.isValid()) {
            context.setUIComponentEnabled(false);
            return;
        }
        List<TscriptParameter> parameters = TscriptCallUtil.getParameters(called);
        if (parameters.isEmpty()) {
            context.setupUIComponentPresentation("<no parameters>", -1, -1, false, false, false, context.getDefaultParameterColor());
            return;
        }
        StringBuilder text = new StringBuilder();
        int highlightStart = -1;
        int highlightEnd = -1;
        int current = context.getCurrentParameterIndex();
        for (int i = 0; i < parameters.size(); i++) {
            if (i > 0) text.append(", ");
            if (i == current) highlightStart = text.length();
            text.append(TscriptPsiUtil.parameterText(parameters.get(i)));
            if (i == current) highlightEnd = text.length();
        }
        context.setupUIComponentPresentation(text.toString(), highlightStart, highlightEnd, false, false, false,
                context.getDefaultParameterColor());
    }

    private static @Nullable TscriptArgumentList findList(PsiFile file, int offset) {
        PsiElement element = file.findElementAt(offset);
        if (element == null && offset > 0) element = file.findElementAt(offset - 1);
        TscriptArgumentList list = PsiTreeUtil.getParentOfType(element, TscriptArgumentList.class);
        if (list == null && offset > 0) {
            list = PsiTreeUtil.getParentOfType(file.findElementAt(offset - 1), TscriptArgumentList.class);
        }
        return list;
    }
}
