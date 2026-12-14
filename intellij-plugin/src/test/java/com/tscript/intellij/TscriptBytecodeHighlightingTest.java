package com.tscript.intellij;

import com.intellij.psi.tree.IElementType;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.bytecode.TscriptBytecodeFileType;
import com.tscript.intellij.bytecode.TscriptBytecodeLexer;
import com.tscript.intellij.bytecode.TscriptBytecodeSyntaxHighlighter;

import com.tscript.compiler.impl.generation.compiled.pool.PoolTag;
import com.tscript.compiler.source.tree.Operation;
import com.tscript.compiler.tools.TscriptBytecodeInspector;
import com.tscript.runtime.core.Opcode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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

    /** Every instruction name, also the binary operations, which are written with the compiler's operation names. */
    public void testAllInstructionNamesAreOpcodes() {
        StringBuilder text = new StringBuilder("0 f stack=1, locals=0, params=[]\n");
        List<String> names = new ArrayList<>();
        Arrays.stream(Opcode.values()).forEach(o -> names.add(o.name()));
        Arrays.stream(Operation.values()).forEach(o -> names.add(o.name()));
        for (int i = 0; i < names.size(); i++) text.append('\t').append(i).append(' ').append(names.get(i)).append(" 1\n");
        List<Token> tokens = lex(text, 0, 0);
        for (String name : names) assertEquals(name, OPCODE, typeOf(tokens, name));
    }

    /** The output of the bytecode inspector for a program with all kinds of instructions and constants. */
    public void testInspectorOutput() {
        String source = """
                var a = 1, b = 2.5e-7, c = true, d = null, s = "text";
                var l = [a < b, a > b, a <= b, a >= b, a << 2, a >> 1, a >>> 1, a == b, a != b];
                var m = [a + b, a - b, a * b, a / b, a // b, a % b, a ^ b, c and c, c or c, c xor c, not c, -a, +a];
                var r = 1:10, x = {"k": [1, 2]};
                var LESS = 3;
                print(LESS, typeof a, l[0], m, r, x, s, d);
                for var i in r do l[0] = i;
                try { throw "e"; } catch var e do print(e);
                class Point {
                public:
                    var x;
                    constructor(x = 0) { this.x = x; }
                    function less(other) { return x < other.x; }
                }
                print(Point(x = 1).less(Point()));
                """;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new TscriptBytecodeInspector().run(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), out,
                new String[]{"main"});
        String text = out.toString(StandardCharsets.UTF_8);
        List<Token> tokens = lex(text, 0, 0);
        assertEquals(text, String.join("", tokens.stream().map(Token::text).toList()));

        // the first word of every instruction is an opcode
        Set<String> instructions = new java.util.TreeSet<>();
        boolean inFunction = false;
        int offset = 0;
        long instructionCount = 0;
        for (String line : text.split("\n", -1)) {
            if (line.matches("\\d+ \\S+ stack=.*")) inFunction = true;
            else if (line.isEmpty() || line.equals("\tlocals:")) inFunction = false;
            else if (inFunction && line.matches("\t\\d+ [A-Z_0-9]+.*")) {
                int start = offset + line.indexOf(' ') + 1;
                Token token = tokens.stream().filter(t -> t.start() == start).findFirst().orElseThrow();
                assertEquals(line, OPCODE, token.type());
                instructions.add(token.text());
                instructionCount++;
            }
            offset += line.length() + 1;
        }
        assertTrue(instructions.toString(), instructions.containsAll(List.of("LESS", "GREATER", "LESS_EQ", "GREATER_EQ",
                "SHIFT_AL", "SHIFT_AR", "SHIFT_LR", "EQUALS", "NOT_EQUALS", "ADD", "IDIV", "POW", "XOR", "NOT", "NEG")));

        // the tags of the constant pool, and nothing else
        Set<String> tags = Arrays.stream(PoolTag.values()).map(Enum::name).collect(Collectors.toSet());
        for (Token token : tokens) {
            if (token.type() == POOL_TAG) assertTrue(token.text(), tags.contains(token.text()));
        }
        // only instructions are opcodes: a global or constant named like an instruction is a name
        assertEquals(instructionCount, tokens.stream().filter(t -> t.type() == OPCODE).count());
        assertTrue(tokens.stream().anyMatch(t -> t.text().equals("LESS") && t.type() == IDENTIFIER));
    }

    public void testValues() {
        String text = """
                included file 1: lib.tscript
                minor: 0

                constant-pool:
                \t0 FLOAT 2.5E-7
                \t1 BOOL true
                \t2 UTF8 LESS

                0 f stack=1, locals=1, params=[x: ref=3]
                \t0 PUSH_BOOL false
                \t1 EXTEND 3 public mutable
                """;
        List<Token> tokens = lex(text, 0, 0);
        assertEquals(SECTION, typeOf(tokens, "included file 1:"));
        assertEquals(HEADER_VALUE, typeOf(tokens, "lib.tscript"));
        assertEquals(NUMBER, typeOf(tokens, "2.5E-7"));
        assertEquals(NUMBER, typeOf(tokens, "true"));
        assertEquals(IDENTIFIER, typeOf(tokens, "LESS"));
        assertEquals(IDENTIFIER, typeOf(tokens, "x"));
        assertEquals(ATTRIBUTE, typeOf(tokens, "ref"));
        assertEquals(NUMBER, typeOf(tokens, "false"));
        assertEquals(OPCODE, typeOf(tokens, "EXTEND"));
        assertEquals(MODIFIER, typeOf(tokens, "public"));
        assertEquals(MODIFIER, typeOf(tokens, "mutable"));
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
