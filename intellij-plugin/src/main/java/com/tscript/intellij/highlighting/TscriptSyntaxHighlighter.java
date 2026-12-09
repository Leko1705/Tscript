package com.tscript.intellij.highlighting;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lexer.TscriptLexer;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

import static com.tscript.intellij.lexer.TscriptTokenTypes.*;

public class TscriptSyntaxHighlighter extends SyntaxHighlighterBase {

    private static final Map<IElementType, TextAttributesKey> ATTRIBUTES = new HashMap<>();

    static {
        fillMap(ATTRIBUTES, KEYWORDS, TscriptColors.KEYWORD);
        fillMap(ATTRIBUTES, OPERATORS, TscriptColors.OPERATOR);
        ATTRIBUTES.put(AND, TscriptColors.OPERATOR_KEYWORD);
        ATTRIBUTES.put(OR, TscriptColors.OPERATOR_KEYWORD);
        ATTRIBUTES.put(XOR, TscriptColors.OPERATOR_KEYWORD);
        ATTRIBUTES.put(NOT, TscriptColors.OPERATOR_KEYWORD);
        ATTRIBUTES.put(TYPEOF, TscriptColors.OPERATOR_KEYWORD);
        ATTRIBUTES.put(STRING, TscriptColors.STRING);
        ATTRIBUTES.put(INTEGER, TscriptColors.NUMBER);
        ATTRIBUTES.put(FLOAT, TscriptColors.NUMBER);
        ATTRIBUTES.put(LINE_COMMENT, TscriptColors.LINE_COMMENT);
        ATTRIBUTES.put(BLOCK_COMMENT, TscriptColors.BLOCK_COMMENT);
        ATTRIBUTES.put(LPAREN, TscriptColors.PARENTHESES);
        ATTRIBUTES.put(RPAREN, TscriptColors.PARENTHESES);
        ATTRIBUTES.put(LBRACKET, TscriptColors.BRACKETS);
        ATTRIBUTES.put(RBRACKET, TscriptColors.BRACKETS);
        ATTRIBUTES.put(LBRACE, TscriptColors.BRACES);
        ATTRIBUTES.put(RBRACE, TscriptColors.BRACES);
        ATTRIBUTES.put(DOT, TscriptColors.DOT);
        ATTRIBUTES.put(COMMA, TscriptColors.COMMA);
        ATTRIBUTES.put(SEMI, TscriptColors.SEMICOLON);
        ATTRIBUTES.put(COLON, TscriptColors.OPERATOR);
        ATTRIBUTES.put(IDENTIFIER, TscriptColors.IDENTIFIER);
        ATTRIBUTES.put(BAD_CHARACTER, TscriptColors.BAD_CHARACTER);
    }

    @Override
    public @NotNull Lexer getHighlightingLexer() {
        return new TscriptLexer();
    }

    @Override
    public TextAttributesKey @NotNull [] getTokenHighlights(IElementType tokenType) {
        return pack(ATTRIBUTES.get(tokenType));
    }
}
