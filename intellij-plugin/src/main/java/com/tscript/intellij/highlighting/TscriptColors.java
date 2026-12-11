package com.tscript.intellij.highlighting;

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.HighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;

import static com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey;

public final class TscriptColors {

    public static final TextAttributesKey KEYWORD = createTextAttributesKey("TSCRIPT_KEYWORD", DefaultLanguageHighlighterColors.KEYWORD);
    public static final TextAttributesKey OPERATOR_KEYWORD = createTextAttributesKey("TSCRIPT_OPERATOR_KEYWORD", DefaultLanguageHighlighterColors.KEYWORD);
    public static final TextAttributesKey STRING = createTextAttributesKey("TSCRIPT_STRING", DefaultLanguageHighlighterColors.STRING);
    public static final TextAttributesKey VALID_ESCAPE = createTextAttributesKey("TSCRIPT_VALID_ESCAPE", DefaultLanguageHighlighterColors.VALID_STRING_ESCAPE);
    public static final TextAttributesKey INVALID_ESCAPE = createTextAttributesKey("TSCRIPT_INVALID_ESCAPE", DefaultLanguageHighlighterColors.INVALID_STRING_ESCAPE);
    public static final TextAttributesKey NUMBER = createTextAttributesKey("TSCRIPT_NUMBER", DefaultLanguageHighlighterColors.NUMBER);
    public static final TextAttributesKey LINE_COMMENT = createTextAttributesKey("TSCRIPT_LINE_COMMENT", DefaultLanguageHighlighterColors.LINE_COMMENT);
    public static final TextAttributesKey BLOCK_COMMENT = createTextAttributesKey("TSCRIPT_BLOCK_COMMENT", DefaultLanguageHighlighterColors.DOC_COMMENT);
    public static final TextAttributesKey OPERATOR = createTextAttributesKey("TSCRIPT_OPERATOR", DefaultLanguageHighlighterColors.OPERATION_SIGN);
    public static final TextAttributesKey PARENTHESES = createTextAttributesKey("TSCRIPT_PARENTHESES", DefaultLanguageHighlighterColors.PARENTHESES);
    public static final TextAttributesKey BRACKETS = createTextAttributesKey("TSCRIPT_BRACKETS", DefaultLanguageHighlighterColors.BRACKETS);
    public static final TextAttributesKey BRACES = createTextAttributesKey("TSCRIPT_BRACES", DefaultLanguageHighlighterColors.BRACES);
    public static final TextAttributesKey DOT = createTextAttributesKey("TSCRIPT_DOT", DefaultLanguageHighlighterColors.DOT);
    public static final TextAttributesKey COMMA = createTextAttributesKey("TSCRIPT_COMMA", DefaultLanguageHighlighterColors.COMMA);
    public static final TextAttributesKey SEMICOLON = createTextAttributesKey("TSCRIPT_SEMICOLON", DefaultLanguageHighlighterColors.SEMICOLON);
    public static final TextAttributesKey IDENTIFIER = createTextAttributesKey("TSCRIPT_IDENTIFIER", DefaultLanguageHighlighterColors.IDENTIFIER);
    public static final TextAttributesKey BAD_CHARACTER = createTextAttributesKey("TSCRIPT_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER);

    // semantic highlighting (annotator)
    public static final TextAttributesKey FUNCTION_DECLARATION = createTextAttributesKey("TSCRIPT_FUNCTION_DECLARATION", DefaultLanguageHighlighterColors.FUNCTION_DECLARATION);
    public static final TextAttributesKey FUNCTION_CALL = createTextAttributesKey("TSCRIPT_FUNCTION_CALL", DefaultLanguageHighlighterColors.FUNCTION_CALL);
    public static final TextAttributesKey METHOD_DECLARATION = createTextAttributesKey("TSCRIPT_METHOD_DECLARATION", DefaultLanguageHighlighterColors.INSTANCE_METHOD);
    public static final TextAttributesKey METHOD_CALL = createTextAttributesKey("TSCRIPT_METHOD_CALL", DefaultLanguageHighlighterColors.FUNCTION_CALL);
    public static final TextAttributesKey STATIC_METHOD_DECLARATION = createTextAttributesKey("TSCRIPT_STATIC_METHOD_DECLARATION", METHOD_DECLARATION);
    public static final TextAttributesKey STATIC_METHOD = createTextAttributesKey("TSCRIPT_STATIC_METHOD", DefaultLanguageHighlighterColors.STATIC_METHOD);
    /** print, exit, ...: lavender in dark and navy in light schemes by default, as builtins in PyCharm. */
    public static final TextAttributesKey BUILTIN_FUNCTION = createTextAttributesKey("TSCRIPT_BUILTIN_FUNCTION", DefaultLanguageHighlighterColors.PREDEFINED_SYMBOL);
    /** Operator (dunder) functions like __str__, at their definitions and where they are used (as in Python). */
    public static final TextAttributesKey OPERATOR_FUNCTION = createTextAttributesKey("TSCRIPT_OPERATOR_FUNCTION", DefaultLanguageHighlighterColors.INSTANCE_METHOD);
    public static final TextAttributesKey CLASS_NAME = createTextAttributesKey("TSCRIPT_CLASS_NAME", DefaultLanguageHighlighterColors.CLASS_NAME);
    /** String, Integer, ...: the same builtin color as the builtin functions by default, as in PyCharm. */
    public static final TextAttributesKey BUILTIN_TYPE = createTextAttributesKey("TSCRIPT_BUILTIN_TYPE", DefaultLanguageHighlighterColors.CLASS_REFERENCE);
    public static final TextAttributesKey ENUM_CONSTANT = createTextAttributesKey("TSCRIPT_ENUM_CONSTANT", DefaultLanguageHighlighterColors.CONSTANT);
    public static final TextAttributesKey NAMESPACE = createTextAttributesKey("TSCRIPT_NAMESPACE", DefaultLanguageHighlighterColors.CLASS_NAME);
    public static final TextAttributesKey MODULE = createTextAttributesKey("TSCRIPT_MODULE", DefaultLanguageHighlighterColors.IDENTIFIER);
    public static final TextAttributesKey PARAMETER = createTextAttributesKey("TSCRIPT_PARAMETER", DefaultLanguageHighlighterColors.PARAMETER);
    /** The name of an explicitly named argument, {@code x} in {@code f(x = 1)}. Cyan by default, as in Kotlin. */
    public static final TextAttributesKey NAMED_ARGUMENT = createTextAttributesKey("TSCRIPT_NAMED_ARGUMENT", PARAMETER);
    /** Unquoted dictionary keys in web-tscript mode (strings there): colored like named arguments (cyan). */
    public static final TextAttributesKey WEB_DICTIONARY_KEY = createTextAttributesKey("TSCRIPT_WEB_DICTIONARY_KEY", NAMED_ARGUMENT);
    public static final TextAttributesKey LOCAL_VARIABLE = createTextAttributesKey("TSCRIPT_LOCAL_VARIABLE", DefaultLanguageHighlighterColors.LOCAL_VARIABLE);
    public static final TextAttributesKey GLOBAL_VARIABLE = createTextAttributesKey("TSCRIPT_GLOBAL_VARIABLE", DefaultLanguageHighlighterColors.GLOBAL_VARIABLE);
    public static final TextAttributesKey CONSTANT = createTextAttributesKey("TSCRIPT_CONSTANT", DefaultLanguageHighlighterColors.CONSTANT);
    public static final TextAttributesKey FIELD = createTextAttributesKey("TSCRIPT_FIELD", DefaultLanguageHighlighterColors.INSTANCE_FIELD);
    public static final TextAttributesKey STATIC_FIELD = createTextAttributesKey("TSCRIPT_STATIC_FIELD", DefaultLanguageHighlighterColors.STATIC_FIELD);
    public static final TextAttributesKey VISIBILITY_LABEL = createTextAttributesKey("TSCRIPT_VISIBILITY_LABEL", DefaultLanguageHighlighterColors.KEYWORD);

    private TscriptColors() {
    }
}
