package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.impl.parse.Token;
import com.tscript.compiler.impl.parse.TscriptScanner;
import com.tscript.compiler.impl.parse.TscriptTokenType;
import com.tscript.compiler.impl.parse.UnicodeReader;
import com.tscript.compiler.impl.utils.Phase;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static com.tscript.compiler.impl.parse.TscriptTokenType.*;

/**
 * The optional style checks of the reference implementation ("checkstyle"):
 * <ul>
 *     <li>the lines of a block must be indented more than the lines around the block, and
 *     consistently within the block (continuation lines may be indented more),</li>
 *     <li>a closing brace at the start of a line must be indented as the line of its
 *     opening brace,</li>
 *     <li>names of variables, functions and namespaces must not start with a capital
 *     letter, names of classes must start with one.</li>
 * </ul>
 * A tab counts as four spaces.
 */
public final class StyleChecker {

    private StyleChecker() {
    }

    private record Tok(Token<TscriptTokenType> token, int line, int indent, boolean firstInLine) {
        TscriptTokenType tag() {
            return token.getTag();
        }
    }

    /** A block: the indentation of its opening line and of its lines (-1 while unknown). */
    private static final class Block {
        final int openLine;
        final int openIndent;
        int indent = -1;

        Block(int openLine, int openIndent) {
            this.openLine = openLine;
            this.openIndent = openIndent;
        }
    }

    public static void check(String source) {
        List<Tok> tokens = tokenize(source);
        checkIndentation(tokens);
        checkNames(tokens);
    }

    private static List<Tok> tokenize(String source) {
        String[] lines = source.split("\n", -1);
        int[] indents = new int[lines.length + 2];
        for (int i = 0; i < lines.length; i++) indents[i + 1] = indentation(lines[i]);

        TscriptScanner scanner = new TscriptScanner(new UnicodeReader(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))));
        List<Tok> tokens = new ArrayList<>();
        int lastLine = 0;
        while (scanner.hasNext()) {
            Token<TscriptTokenType> token = scanner.consume();
            int line = token.getLocation().line();
            tokens.add(new Tok(token, line, line < indents.length ? indents[line] : 0, line != lastLine));
            lastLine = line;
        }
        return tokens;
    }

    private static int indentation(String line) {
        int indent = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ' ') indent++;
            else if (c == '\t') indent += 4;
            else break;
        }
        return indent;
    }

    private static void checkIndentation(List<Tok> tokens) {
        Deque<Block> blocks = new ArrayDeque<>();
        Block top = new Block(0, -1);
        top.indent = 0;
        blocks.push(top);

        for (Tok tok : tokens) {
            if (tok.tag() == CURVED_CLOSED) {
                Block block = blocks.size() > 1 ? blocks.pop() : blocks.peek();
                if (tok.firstInLine() && tok.indent() != block.openIndent && block.openLine != 0)
                    throw error("coding style violation; inconsistent block indentation: the closing brace must be indented as the line of the opening brace", tok);
                continue;
            }
            if (tok.firstInLine() && !isExempt(tok)) {
                Block block = blocks.peek();
                if (block.indent < 0) {
                    if (tok.line() != block.openLine) {
                        Block outer = outer(blocks);
                        if (tok.indent() <= outer.indent)
                            throw error("coding style violation; invalid line indentation: the lines of a block must be indented more than the lines around it", tok);
                        block.indent = tok.indent();
                    }
                }
                else if (tok.indent() < block.indent) {
                    throw error("coding style violation; invalid line indentation: the lines of a block must be indented consistently", tok);
                }
            }
            if (tok.tag() == CURVED_OPEN) {
                blocks.push(new Block(tok.line(), tok.indent()));
            }
        }
    }

    /** Visibility labels (public:) and lines starting with ':' (super constructor calls) may be indented less. */
    private static boolean isExempt(Tok tok) {
        return tok.tag() == PUBLIC || tok.tag() == PROTECTED || tok.tag() == PRIVATE || tok.tag() == COLON;
    }

    private static Block outer(Deque<Block> blocks) {
        var iterator = blocks.iterator();
        iterator.next();
        return iterator.hasNext() ? iterator.next() : blocks.peekLast();
    }

    private static void checkNames(List<Tok> tokens) {
        for (int i = 0; i + 1 < tokens.size(); i++) {
            TscriptTokenType tag = tokens.get(i).tag();
            Tok next = tokens.get(i + 1);
            if (next.tag() != IDENTIFIER) continue;
            String name = next.token().getLexeme();
            switch (tag) {
                case VAR, CONST -> checkLowerCase("variable", name, next);
                case FUNCTION -> checkLowerCase("function", name, next);
                case NAMESPACE -> checkLowerCase("namespace", name, next);
                case CLASS -> {
                    if (!Character.isUpperCase(name.charAt(0)))
                        throw error("coding style violation; the name of class '" + name + "' should start with a capital letter", next);
                }
                default -> {}
            }
        }
    }

    private static void checkLowerCase(String kind, String name, Tok tok) {
        if (Character.isUpperCase(name.charAt(0)))
            throw error("coding style violation; the name of " + kind + " '" + name + "' should start with a lower case letter or '_'", tok);
    }

    private static CompileException error(String message, Tok tok) {
        Location location = tok.token().getLocation();
        return new CompileException(message, location, Phase.CHECKING);
    }
}
