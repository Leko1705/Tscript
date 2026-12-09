package com.tscript.intellij.bytecode;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;

public interface TscriptBytecodeTokenTypes {

    /** {@code magic:}, {@code globals:}, {@code constant-pool:}, {@code locals:}, ... */
    IElementType SECTION = token("SECTION");
    /** The value of a header line, e.g. the module name or the source file. */
    IElementType HEADER_VALUE = token("HEADER_VALUE");
    IElementType OPCODE = token("OPCODE");
    /** The tag of a constant pool entry: {@code INTEGER}, {@code STRING}, {@code UTF8}, ... */
    IElementType POOL_TAG = token("POOL_TAG");
    /** {@code PUBLIC}, {@code static}, {@code const}, {@code abstract}, ... */
    IElementType MODIFIER = token("MODIFIER");
    /** The name of a function or class: {@code 0 sum stack=3, ...}. */
    IElementType DECLARATION = token("DECLARATION");
    /** {@code stack=}, {@code ref:}, ... */
    IElementType ATTRIBUTE = token("ATTRIBUTE");
    /** {@code Function<print>}, {@code Type<Integer>}. */
    IElementType BUILTIN = token("BUILTIN");
    IElementType STRING = token("STRING");
    IElementType NUMBER = token("NUMBER");
    IElementType IDENTIFIER = token("IDENTIFIER");
    IElementType PARENTHESIS = token("PARENTHESIS");
    IElementType BRACKET = token("BRACKET");
    IElementType BRACE = token("BRACE");
    IElementType COMMA = token("COMMA");
    IElementType OPERATOR = token("OPERATOR");
    IElementType COMMENT = token("COMMENT");
    IElementType WHITE_SPACE = TokenType.WHITE_SPACE;

    IFileElementType FILE = new IFileElementType("TSCRIPT_BYTECODE_FILE", TscriptBytecodeLanguage.INSTANCE);

    TokenSet COMMENTS = TokenSet.create(COMMENT);
    TokenSet WHITESPACES = TokenSet.create(WHITE_SPACE);
    TokenSet STRINGS = TokenSet.create(STRING);

    private static IElementType token(String name) {
        return new IElementType("TSCRIPTI_" + name, TscriptBytecodeLanguage.INSTANCE);
    }
}
