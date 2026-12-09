package com.tscript.intellij.bytecode;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighter;
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase;
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

import static com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey;

public class TscriptBytecodeSyntaxHighlighter extends SyntaxHighlighterBase {

    public static final TextAttributesKey SECTION = key("SECTION", DefaultLanguageHighlighterColors.METADATA);
    public static final TextAttributesKey HEADER_VALUE = key("HEADER_VALUE", DefaultLanguageHighlighterColors.IDENTIFIER);
    public static final TextAttributesKey OPCODE = key("OPCODE", DefaultLanguageHighlighterColors.KEYWORD);
    public static final TextAttributesKey POOL_TAG = key("POOL_TAG", DefaultLanguageHighlighterColors.CONSTANT);
    public static final TextAttributesKey MODIFIER = key("MODIFIER", DefaultLanguageHighlighterColors.KEYWORD);
    public static final TextAttributesKey DECLARATION = key("DECLARATION", DefaultLanguageHighlighterColors.FUNCTION_DECLARATION);
    public static final TextAttributesKey ATTRIBUTE = key("ATTRIBUTE", DefaultLanguageHighlighterColors.INSTANCE_FIELD);
    public static final TextAttributesKey BUILTIN = key("BUILTIN", DefaultLanguageHighlighterColors.PREDEFINED_SYMBOL);
    public static final TextAttributesKey STRING = key("STRING", DefaultLanguageHighlighterColors.STRING);
    public static final TextAttributesKey NUMBER = key("NUMBER", DefaultLanguageHighlighterColors.NUMBER);
    public static final TextAttributesKey IDENTIFIER = key("IDENTIFIER", DefaultLanguageHighlighterColors.IDENTIFIER);
    public static final TextAttributesKey PARENTHESES = key("PARENTHESES", DefaultLanguageHighlighterColors.PARENTHESES);
    public static final TextAttributesKey BRACKETS = key("BRACKETS", DefaultLanguageHighlighterColors.BRACKETS);
    public static final TextAttributesKey BRACES = key("BRACES", DefaultLanguageHighlighterColors.BRACES);
    public static final TextAttributesKey COMMA = key("COMMA", DefaultLanguageHighlighterColors.COMMA);
    public static final TextAttributesKey OPERATOR = key("OPERATOR", DefaultLanguageHighlighterColors.OPERATION_SIGN);
    public static final TextAttributesKey COMMENT = key("COMMENT", DefaultLanguageHighlighterColors.LINE_COMMENT);

    private static final Map<IElementType, TextAttributesKey> KEYS = Map.ofEntries(
            Map.entry(TscriptBytecodeTokenTypes.SECTION, SECTION),
            Map.entry(TscriptBytecodeTokenTypes.HEADER_VALUE, HEADER_VALUE),
            Map.entry(TscriptBytecodeTokenTypes.OPCODE, OPCODE),
            Map.entry(TscriptBytecodeTokenTypes.POOL_TAG, POOL_TAG),
            Map.entry(TscriptBytecodeTokenTypes.MODIFIER, MODIFIER),
            Map.entry(TscriptBytecodeTokenTypes.DECLARATION, DECLARATION),
            Map.entry(TscriptBytecodeTokenTypes.ATTRIBUTE, ATTRIBUTE),
            Map.entry(TscriptBytecodeTokenTypes.BUILTIN, BUILTIN),
            Map.entry(TscriptBytecodeTokenTypes.STRING, STRING),
            Map.entry(TscriptBytecodeTokenTypes.NUMBER, NUMBER),
            Map.entry(TscriptBytecodeTokenTypes.IDENTIFIER, IDENTIFIER),
            Map.entry(TscriptBytecodeTokenTypes.PARENTHESIS, PARENTHESES),
            Map.entry(TscriptBytecodeTokenTypes.BRACKET, BRACKETS),
            Map.entry(TscriptBytecodeTokenTypes.BRACE, BRACES),
            Map.entry(TscriptBytecodeTokenTypes.COMMA, COMMA),
            Map.entry(TscriptBytecodeTokenTypes.OPERATOR, OPERATOR),
            Map.entry(TscriptBytecodeTokenTypes.COMMENT, COMMENT));

    private static TextAttributesKey key(String name, TextAttributesKey fallback) {
        return createTextAttributesKey("TSCRIPTI_" + name, fallback);
    }

    @Override
    public @NotNull Lexer getHighlightingLexer() {
        return new TscriptBytecodeLexer();
    }

    @Override
    public TextAttributesKey @NotNull [] getTokenHighlights(IElementType tokenType) {
        return pack(KEYS.get(tokenType));
    }

    public static class Factory extends SyntaxHighlighterFactory {
        @Override
        public @NotNull SyntaxHighlighter getSyntaxHighlighter(Project project, VirtualFile virtualFile) {
            return new TscriptBytecodeSyntaxHighlighter();
        }
    }
}
