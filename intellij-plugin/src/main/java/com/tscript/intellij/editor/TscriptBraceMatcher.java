package com.tscript.intellij.editor;

import com.intellij.lang.BracePair;
import com.intellij.lang.PairedBraceMatcher;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TscriptBraceMatcher implements PairedBraceMatcher {

    private static final BracePair[] PAIRS = {
            new BracePair(TscriptTokenTypes.LBRACE, TscriptTokenTypes.RBRACE, true),
            new BracePair(TscriptTokenTypes.LBRACKET, TscriptTokenTypes.RBRACKET, false),
            new BracePair(TscriptTokenTypes.LPAREN, TscriptTokenTypes.RPAREN, false),
    };

    @Override
    public BracePair @NotNull [] getPairs() {
        return PAIRS;
    }

    @Override
    public boolean isPairedBracesAllowedBeforeType(@NotNull IElementType lbraceType, @Nullable IElementType contextType) {
        return contextType == null
                || TscriptTokenTypes.WHITESPACES.contains(contextType)
                || TscriptTokenTypes.COMMENTS.contains(contextType)
                || contextType == TscriptTokenTypes.SEMI
                || contextType == TscriptTokenTypes.COMMA
                || contextType == TscriptTokenTypes.RPAREN
                || contextType == TscriptTokenTypes.RBRACKET
                || contextType == TscriptTokenTypes.RBRACE;
    }

    @Override
    public int getCodeConstructStart(PsiFile file, int openingBraceOffset) {
        return openingBraceOffset;
    }
}
