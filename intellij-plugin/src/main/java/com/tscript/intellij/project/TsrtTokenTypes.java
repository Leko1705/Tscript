package com.tscript.intellij.project;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;

public interface TsrtTokenTypes {

    IElementType COMMAND = new IElementType("TSRT_COMMAND", TsrtLanguage.INSTANCE);
    IElementType ARGUMENT = new IElementType("TSRT_ARGUMENT", TsrtLanguage.INSTANCE);
    IElementType COMMENT = new IElementType("TSRT_COMMENT", TsrtLanguage.INSTANCE);
    IElementType WHITE_SPACE = TokenType.WHITE_SPACE;

    IElementType ENTRY = new IElementType("TSRT_ENTRY", TsrtLanguage.INSTANCE);
    IFileElementType FILE = new IFileElementType("TSRT_FILE", TsrtLanguage.INSTANCE);

    TokenSet COMMENTS = TokenSet.create(COMMENT);
    TokenSet WHITESPACES = TokenSet.create(WHITE_SPACE);
}
