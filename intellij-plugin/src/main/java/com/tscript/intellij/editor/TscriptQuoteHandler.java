package com.tscript.intellij.editor;

import com.intellij.codeInsight.editorActions.SimpleTokenSetQuoteHandler;
import com.tscript.intellij.lexer.TscriptTokenTypes;

public class TscriptQuoteHandler extends SimpleTokenSetQuoteHandler {

    public TscriptQuoteHandler() {
        super(TscriptTokenTypes.STRING);
    }
}
