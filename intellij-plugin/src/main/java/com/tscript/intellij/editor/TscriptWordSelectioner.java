package com.tscript.intellij.editor;

import com.intellij.codeInsight.editorActions.ExtendWordSelectionHandlerBase;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Selects the content of a string literal without the quotes. */
public class TscriptWordSelectioner extends ExtendWordSelectionHandlerBase {

    @Override
    public boolean canSelect(@NotNull PsiElement e) {
        return e.getNode() != null && e.getNode().getElementType() == TscriptTokenTypes.STRING;
    }

    @Override
    public List<TextRange> select(@NotNull PsiElement e, @NotNull CharSequence editorText, int cursorOffset, @NotNull Editor editor) {
        TextRange range = e.getTextRange();
        if (range.getLength() >= 2 && e.getText().endsWith("\"")) {
            return List.of(new TextRange(range.getStartOffset() + 1, range.getEndOffset() - 1));
        }
        return List.of();
    }
}
