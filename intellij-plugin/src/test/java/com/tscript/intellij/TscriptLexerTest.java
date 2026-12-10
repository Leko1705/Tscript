package com.tscript.intellij;

import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import junit.framework.TestCase;

import java.util.ArrayList;
import java.util.List;

public class TscriptLexerTest extends TestCase {

    private static List<String> lex(String text) {
        TscriptLexer lexer = new TscriptLexer();
        lexer.start(text);
        List<String> tokens = new ArrayList<>();
        while (lexer.getTokenType() != null) {
            IElementType type = lexer.getTokenType();
            if (type != TscriptTokenTypes.WHITE_SPACE) tokens.add(type.getDebugName() + ":" + lexer.getTokenText());
            lexer.advance();
        }
        return tokens;
    }

    public void testKeywordsAndIdentifiers() {
        assertEquals(List.of("VAR:var", "IDENTIFIER:x_y", "=:=", "TRUE:true", ";:;"), lex("var x_y = true;"));
    }

    public void testIdentifiersWithDigits() {
        // like the compiler: letters, digits (not first) and underscores
        assertEquals(List.of("IDENTIFIER:x1", "IDENTIFIER:_a2b"), lex("x1 _a2b"));
        assertEquals(List.of("INTEGER:1", "IDENTIFIER:x"), lex("1x"));
    }

    public void testInIsNoKeyword() {
        assertEquals(List.of("VAR:var", "IDENTIFIER:in", ";:;"), lex("var in;"));
    }

    public void testReservedKeywords() {
        assertEquals(List.of("INCLUDE:include", "EXPORT:export", "OPERATOR:operator"), lex("include export operator"));
    }

    public void testExponentsAndHex() {
        assertEquals(List.of("FLOAT:1e3", "FLOAT:2.5E-3", "INTEGER:0xff", "IDENTIFIER:e"), lex("1e3 2.5E-3 0xff e"));
    }

    public void testNumbers() {
        assertEquals(List.of("INTEGER:0b1000", "INTEGER:0o10", "INTEGER:0xFF", "INTEGER:1_000", "FLOAT:3.14", "FLOAT:.5"),
                lex("0b1000 0o10 0xFF 1_000 3.14 .5"));
    }

    public void testRangeIsNotAFloat() {
        assertEquals(List.of("INTEGER:0", ":::", "IDENTIFIER:n"), lex("0:n"));
    }

    public void testOperatorsLongestMatch() {
        // '++' are two operators, as in the reference implementation: --5 == 5
        assertEquals(List.of(">>>=:>>>=", ">>>:>>>", "//=://=", "//://", "<=:<=", "!=:!=", "+:+", "+:+", "^=:^="),
                lex(">>>= >>> //= // <= != ++ ^="));
    }

    public void testComments() {
        assertEquals(List.of("LINE_COMMENT:# line", "BLOCK_COMMENT:#* block\n *#", "IDENTIFIER:x"),
                lex("# line\n#* block\n *# x"));
    }

    public void testStringsEndAtLineBreaks() {
        assertEquals(List.of("STRING:\"abc", "IDENTIFIER:x"), lex("\"abc\nx"));
    }

    public void testStringsWithEscapes() {
        assertEquals(List.of("STRING:\"a\\\"b\\n\"", ";:;"), lex("\"a\\\"b\\n\";"));
    }

    public void testUnterminatedConstructsDoNotFail() {
        assertEquals(List.of("STRING:\"abc"), lex("\"abc"));
        assertEquals(List.of("BLOCK_COMMENT:#* abc"), lex("#* abc"));
        assertEquals(List.of("BAD_CHARACTER:!", "BAD_CHARACTER:&"), lex("! &"));
    }
}
