package com.tscript.intellij.debugger;

import com.intellij.codeInsight.highlighting.HighlightErrorFilter;
import com.intellij.psi.PsiErrorElement;
import org.jetbrains.annotations.NotNull;

/** Hides syntax errors in debugger expressions (an expression lacks the ';' of a statement). */
public class TscriptHighlightErrorFilter extends HighlightErrorFilter {

    @Override
    public boolean shouldHighlightErrorElement(@NotNull PsiErrorElement element) {
        return !TscriptDebuggerEditorsProvider.isDebuggerFragment(element.getContainingFile());
    }
}
