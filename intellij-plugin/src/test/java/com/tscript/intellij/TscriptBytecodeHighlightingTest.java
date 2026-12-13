package com.tscript.intellij;

import com.intellij.psi.tree.IElementType;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.bytecode.TscriptBytecodeFileType;
import com.tscript.intellij.bytecode.TscriptBytecodeLexer;
import com.tscript.intellij.bytecode.TscriptBytecodeSyntaxHighlighter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.tscript.intellij.bytecode.TscriptBytecodeTokenTypes.*;

public class TscriptBytecodeHighlightingTest extends BasePlatformTestCase {

    private record Token(String text, IElementType type, int start, int state) {}

    private static List<Token> lex(CharSequence text, int start, int state) {
        TscriptBytecodeLexer lexer = new TscriptBytecodeLexer();
        lexer.start(text, start, text.length(), state);
        List<Token> tokens = new ArrayList<>();
        while (lexer.getTokenType() != null) {
            tokens.add(new Token(text.subSequence(lexer.getTokenStart(), lexer.getTokenEnd()).toString(),
                    lexer.getTokenType(), lexer.getTokenStart(), lexer.getState()));
            lexer.advance();
        }
        return tokens;
    }

    private static IElementType typeOf(List<Token> tokens, String text) {
        return tokens.stream().filter(t -> t.text().equals(text)).findFirst().orElseThrow(() -> new AssertionError(text)).type();
    }

    public void testTokens() {
        String text = """
                magic: 0xDEAD
                module-name: main
                source: /home/me/src/main.tscript

                globals:
                \tconst square PUBLIC
                \tvar use#0 PRIVATE

                constant-pool:
                \t0 STRING "a "quoted"
                text"
                \t1 UTF8 print
                \t2 TYPE Type<Integer>

                0 math@static stack=2, locals=1, params=[x, daemon: ref=10]
                \t0 NEW_LINE 3
                \t1 LOAD_BUILTIN Function<print>
                \t2 PUSH_INT -1
                \tlocals:
                \t\t0 x [2, 18)

                3 net.Client: -1 (abstract) {
                \tconstructor:[ref:13, PUBLIC]
                \tstatic currentThread PRIVATE
                }
                """;
        List<Token> tokens = lex(text, 0, 0);
        assertEquals(SECTION, typeOf(tokens, "magic:"));
        assertEquals(NUMBER, typeOf(tokens, "0xDEAD"));
        assertEquals(SECTION, typeOf(tokens, "module-name:"));
        assertEquals(HEADER_VALUE, typeOf(tokens, "main"));
        assertEquals(HEADER_VALUE, typeOf(tokens, "/home/me/src/main.tscript"));
        assertEquals(SECTION, typeOf(tokens, "constant-pool:"));
        assertEquals(MODIFIER, typeOf(tokens, "const"));
        assertEquals(MODIFIER, typeOf(tokens, "var"));
        assertEquals(IDENTIFIER, typeOf(tokens, "use#0"));
        assertEquals(MODIFIER, typeOf(tokens, "PRIVATE"));
        assertEquals(POOL_TAG, typeOf(tokens, "STRING"));
        assertEquals(STRING, typeOf(tokens, "\"a \"quoted\"\ntext\""));
        assertEquals(POOL_TAG, typeOf(tokens, "UTF8"));
        assertEquals(BUILTIN, typeOf(tokens, "Type<Integer>"));
        assertEquals(DECLARATION, typeOf(tokens, "math@static"));
        assertEquals(ATTRIBUTE, typeOf(tokens, "stack"));
        assertEquals(ATTRIBUTE, typeOf(tokens, "ref"));
        assertEquals(OPCODE, typeOf(tokens, "NEW_LINE"));
        assertEquals(OPCODE, typeOf(tokens, "LOAD_BUILTIN"));
        assertEquals(BUILTIN, typeOf(tokens, "Function<print>"));
        assertEquals(NUMBER, typeOf(tokens, "-1"));
        assertEquals(SECTION, typeOf(tokens, "locals:"));
        assertEquals(IDENTIFIER, typeOf(tokens, "x"));
        assertEquals(DECLARATION, typeOf(tokens, "net.Client"));
        assertEquals(MODIFIER, typeOf(tokens, "abstract"));
        assertEquals(SECTION, typeOf(tokens, "constructor:"));
        assertEquals(MODIFIER, typeOf(tokens, "PUBLIC"));
        assertEquals(MODIFIER, typeOf(tokens, "static"));
        assertEquals(BRACE, typeOf(tokens, "{"));
    }

    /** The editor relexes from tokens with the initial state; this must give the same tokens. */
    public void testRestartOnRealFile() throws Exception {
        Path inspected = Path.of(System.getProperty("user.dir")).resolveSibling("exampleProject/out/inspect/tetris.tscripti");
        if (!Files.exists(inspected)) return;
        String text = Files.readString(inspected);
        List<Token> all = lex(text, 0, 0);
        assertEquals(text, String.join("", all.stream().map(Token::text).toList()));
        assertFalse(all.stream().anyMatch(t -> t.type() == null));
        for (int i = 0; i < all.size(); i += 97) {
            Token from = all.get(i);
            if (from.state() != 0) continue;
            assertEquals(all.subList(i, all.size()), lex(text, from.start(), 0));
        }
        assertTrue(all.stream().filter(t -> t.type() == OPCODE).count() > 500);
        // every STRING entry of the constant pool is one string, also those with quotes and line breaks
        long stringEntries = all.stream().filter(t -> t.type() == POOL_TAG && t.text().equals("STRING")).count();
        assertEquals(stringEntries, all.stream().filter(t -> t.type() == STRING).count());
    }

    public void testFileTypeAndHighlighter() {
        myFixture.configureByText("main.tscripti", "0 f stack=1, locals=0, params=[]\n\t0 PUSH_NULL\n\t1 RETURN\n");
        assertEquals(TscriptBytecodeFileType.INSTANCE, myFixture.getFile().getFileType());
        myFixture.checkHighlighting();
        assertEquals(TscriptBytecodeSyntaxHighlighter.OPCODE.getExternalName(),
                new TscriptBytecodeSyntaxHighlighter().getTokenHighlights(OPCODE)[0].getExternalName());
    }
}
