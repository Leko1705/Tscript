package com.tscript.intellij.lexer;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Token types of the Tscript language. They mirror {@code com.tscript.compiler.impl.parse.TscriptTokenType}.
 */
public interface TscriptTokenTypes {

    IElementType WHITE_SPACE = TokenType.WHITE_SPACE;
    IElementType BAD_CHARACTER = TokenType.BAD_CHARACTER;

    IElementType LINE_COMMENT = new TscriptTokenType("LINE_COMMENT");
    IElementType BLOCK_COMMENT = new TscriptTokenType("BLOCK_COMMENT");

    IElementType IDENTIFIER = new TscriptTokenType("IDENTIFIER");
    IElementType INTEGER = new TscriptTokenType("INTEGER");
    IElementType FLOAT = new TscriptTokenType("FLOAT");
    IElementType STRING = new TscriptTokenType("STRING");

    // keywords
    IElementType TRUE = new TscriptKeywordType("true");
    IElementType FALSE = new TscriptKeywordType("false");
    IElementType NULL = new TscriptKeywordType("null");
    IElementType FUNCTION = new TscriptKeywordType("function");
    IElementType RETURN = new TscriptKeywordType("return");
    IElementType NATIVE = new TscriptKeywordType("native");
    IElementType CLASS = new TscriptKeywordType("class");
    IElementType ENUM = new TscriptKeywordType("enum");
    IElementType CONSTRUCTOR = new TscriptKeywordType("constructor");
    IElementType PUBLIC = new TscriptKeywordType("public");
    IElementType PRIVATE = new TscriptKeywordType("private");
    IElementType PROTECTED = new TscriptKeywordType("protected");
    IElementType ABSTRACT = new TscriptKeywordType("abstract");
    IElementType OVERRIDDEN = new TscriptKeywordType("overridden");
    IElementType STATIC = new TscriptKeywordType("static");
    IElementType THIS = new TscriptKeywordType("this");
    IElementType SUPER = new TscriptKeywordType("super");
    IElementType VAR = new TscriptKeywordType("var");
    IElementType CONST = new TscriptKeywordType("const");
    IElementType IF = new TscriptKeywordType("if");
    IElementType SWITCH = new TscriptKeywordType("switch");
    IElementType CASE = new TscriptKeywordType("case");
    IElementType DEFAULT = new TscriptKeywordType("default");
    IElementType THEN = new TscriptKeywordType("then");
    IElementType ELSE = new TscriptKeywordType("else");
    IElementType WHILE = new TscriptKeywordType("while");
    IElementType DO = new TscriptKeywordType("do");
    IElementType FOR = new TscriptKeywordType("for");
    IElementType IN = new TscriptKeywordType("in");
    IElementType BREAK = new TscriptKeywordType("break");
    IElementType CONTINUE = new TscriptKeywordType("continue");
    IElementType TRY = new TscriptKeywordType("try");
    IElementType CATCH = new TscriptKeywordType("catch");
    IElementType THROW = new TscriptKeywordType("throw");
    IElementType TYPEOF = new TscriptKeywordType("typeof");
    IElementType AND = new TscriptKeywordType("and");
    IElementType OR = new TscriptKeywordType("or");
    IElementType XOR = new TscriptKeywordType("xor");
    IElementType NOT = new TscriptKeywordType("not");
    IElementType MODULE = new TscriptKeywordType("module");
    IElementType IMPORT = new TscriptKeywordType("import");
    IElementType FROM = new TscriptKeywordType("from");
    IElementType USE = new TscriptKeywordType("use");
    IElementType NAMESPACE = new TscriptKeywordType("namespace");
    IElementType INCLUDE = new TscriptKeywordType("include");
    /** reserved for future use */
    IElementType EXPORT = new TscriptKeywordType("export");
    /** reserved for future use */
    IElementType OPERATOR = new TscriptKeywordType("operator");

    // operators
    IElementType EQ_ASSIGN = new TscriptTokenType("=");
    IElementType ADD_ASSIGN = new TscriptTokenType("+=");
    IElementType SUB_ASSIGN = new TscriptTokenType("-=");
    IElementType MUL_ASSIGN = new TscriptTokenType("*=");
    IElementType DIV_ASSIGN = new TscriptTokenType("/=");
    IElementType IDIV_ASSIGN = new TscriptTokenType("//=");
    IElementType MOD_ASSIGN = new TscriptTokenType("%=");
    IElementType POW_ASSIGN = new TscriptTokenType("^=");
    IElementType SHIFT_AL_ASSIGN = new TscriptTokenType("<<=");
    IElementType SHIFT_AR_ASSIGN = new TscriptTokenType(">>=");
    IElementType SHIFT_LR_ASSIGN = new TscriptTokenType(">>>=");
    IElementType PLUS = new TscriptTokenType("+");
    IElementType MINUS = new TscriptTokenType("-");
    IElementType MUL = new TscriptTokenType("*");
    IElementType DIV = new TscriptTokenType("/");
    IElementType IDIV = new TscriptTokenType("//");
    IElementType MOD = new TscriptTokenType("%");
    IElementType POW = new TscriptTokenType("^");
    IElementType SHIFT_AL = new TscriptTokenType("<<");
    IElementType SHIFT_AR = new TscriptTokenType(">>");
    IElementType SHIFT_LR = new TscriptTokenType(">>>");
    IElementType EQUALS = new TscriptTokenType("==");
    IElementType NOT_EQUALS = new TscriptTokenType("!=");
    IElementType LESS = new TscriptTokenType("<");
    IElementType GREATER = new TscriptTokenType(">");
    IElementType LESS_EQ = new TscriptTokenType("<=");
    IElementType GREATER_EQ = new TscriptTokenType(">=");

    // punctuation
    IElementType LBRACE = new TscriptTokenType("{");
    IElementType RBRACE = new TscriptTokenType("}");
    IElementType LBRACKET = new TscriptTokenType("[");
    IElementType RBRACKET = new TscriptTokenType("]");
    IElementType LPAREN = new TscriptTokenType("(");
    IElementType RPAREN = new TscriptTokenType(")");
    IElementType DOT = new TscriptTokenType(".");
    IElementType COMMA = new TscriptTokenType(",");
    IElementType SEMI = new TscriptTokenType(";");
    IElementType COLON = new TscriptTokenType(":");
    /** Separates the alternatives of a type hint: {@code x: Integer | Null}. */
    IElementType BAR = new TscriptTokenType("|");

    TokenSet COMMENTS = TokenSet.create(LINE_COMMENT, BLOCK_COMMENT);
    TokenSet WHITESPACES = TokenSet.create(WHITE_SPACE);
    TokenSet STRINGS = TokenSet.create(STRING);
    TokenSet NUMBERS = TokenSet.create(INTEGER, FLOAT);
    TokenSet LITERAL_KEYWORDS = TokenSet.create(TRUE, FALSE, NULL);

    TokenSet KEYWORDS = TokenSet.create(
            TRUE, FALSE, NULL, FUNCTION, RETURN, NATIVE, CLASS, ENUM, CONSTRUCTOR, PUBLIC, PRIVATE,
            PROTECTED, ABSTRACT, OVERRIDDEN, STATIC, THIS, SUPER, VAR, CONST, IF, SWITCH, CASE, DEFAULT,
            THEN, ELSE, WHILE, DO, FOR, IN, BREAK, CONTINUE, TRY, CATCH, THROW, TYPEOF, AND, OR, XOR, NOT,
            MODULE, IMPORT, FROM, USE, NAMESPACE, INCLUDE, EXPORT, OPERATOR);

    TokenSet VISIBILITIES = TokenSet.create(PUBLIC, PRIVATE, PROTECTED);

    TokenSet ASSIGN_OPERATORS = TokenSet.create(
            EQ_ASSIGN, ADD_ASSIGN, SUB_ASSIGN, MUL_ASSIGN, DIV_ASSIGN, IDIV_ASSIGN, MOD_ASSIGN, POW_ASSIGN,
            SHIFT_AL_ASSIGN, SHIFT_AR_ASSIGN, SHIFT_LR_ASSIGN);

    TokenSet OPERATORS = TokenSet.orSet(ASSIGN_OPERATORS, TokenSet.create(
            PLUS, MINUS, MUL, DIV, IDIV, MOD, POW, SHIFT_AL, SHIFT_AR, SHIFT_LR, EQUALS, NOT_EQUALS, LESS, GREATER,
            LESS_EQ, GREATER_EQ));

    TokenSet BRACES = TokenSet.create(LBRACE, RBRACE);
    TokenSet BRACKETS = TokenSet.create(LBRACKET, RBRACKET);
    TokenSet PARENTHESES = TokenSet.create(LPAREN, RPAREN);

    /** Keyword lexemes mapped to their token types. */
    Map<String, IElementType> KEYWORD_MAP = Keywords.build();

    /** Operator and punctuation lexemes mapped to their token types. */
    Map<String, IElementType> SYMBOL_MAP = Keywords.symbols();

    final class Keywords {
        private Keywords() {
        }

        private static Map<String, IElementType> build() {
            Map<String, IElementType> map = new LinkedHashMap<>();
            for (IElementType type : KEYWORDS.getTypes()) {
                // 'in' is no keyword (as in the reference implementation): the lexer returns an
                // identifier, the parser turns it into IN in for loops
                if (type == IN) continue;
                map.put(((TscriptKeywordType) type).getKeyword(), type);
            }
            return Collections.unmodifiableMap(map);
        }

        private static Map<String, IElementType> symbols() {
            Map<String, IElementType> map = new LinkedHashMap<>();
            IElementType[] all = {EQ_ASSIGN, ADD_ASSIGN, SUB_ASSIGN, MUL_ASSIGN, DIV_ASSIGN, IDIV_ASSIGN, MOD_ASSIGN,
                    POW_ASSIGN, SHIFT_AL_ASSIGN, SHIFT_AR_ASSIGN, SHIFT_LR_ASSIGN, PLUS, MINUS, MUL, DIV, IDIV, MOD, POW,
                    SHIFT_AL, SHIFT_AR, SHIFT_LR, EQUALS, NOT_EQUALS, LESS, GREATER, LESS_EQ, GREATER_EQ,
                    LBRACE, RBRACE, LBRACKET, RBRACKET, LPAREN, RPAREN, DOT, COMMA, SEMI, COLON, BAR};
            for (IElementType type : all) {
                map.put(type.getDebugName(), type);
            }
            return Collections.unmodifiableMap(map);
        }
    }
}
