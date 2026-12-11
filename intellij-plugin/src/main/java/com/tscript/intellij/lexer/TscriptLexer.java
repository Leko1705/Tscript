package com.tscript.intellij.lexer;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static com.tscript.intellij.lexer.TscriptTokenTypes.*;

/**
 * Hand written lexer for Tscript. It follows the rules of the compiler's {@code TscriptScanner}
 * but never fails: malformed input is reported as {@link TscriptTokenTypes#BAD_CHARACTER}.
 * <p>
 * The lexer has no state between tokens (every token is lexed in state 0), which makes it
 * trivially restartable for incremental highlighting.
 */
public class TscriptLexer extends LexerBase {

    private CharSequence buffer;
    private int endOffset;
    private int tokenStart;
    private int tokenEnd;
    private IElementType tokenType;

    @Override
    public void start(@NotNull CharSequence buffer, int startOffset, int endOffset, int initialState) {
        this.buffer = buffer;
        this.endOffset = endOffset;
        this.tokenEnd = startOffset;
        advance();
    }

    @Override
    public int getState() {
        return 0;
    }

    @Override
    public @Nullable IElementType getTokenType() {
        return tokenType;
    }

    @Override
    public int getTokenStart() {
        return tokenStart;
    }

    @Override
    public int getTokenEnd() {
        return tokenEnd;
    }

    @Override
    public @NotNull CharSequence getBufferSequence() {
        return buffer;
    }

    @Override
    public int getBufferEnd() {
        return endOffset;
    }

    @Override
    public void advance() {
        tokenStart = tokenEnd;
        if (tokenStart >= endOffset) {
            tokenType = null;
            return;
        }
        int pos = tokenStart;
        char c = buffer.charAt(pos);

        if (Character.isWhitespace(c)) {
            while (pos < endOffset && Character.isWhitespace(buffer.charAt(pos))) pos++;
            finish(pos, WHITE_SPACE);
        }
        else if (c == '#') {
            lexComment(pos);
        }
        else if (c == '"') {
            lexString(pos);
        }
        else if (isDigit(c)) {
            lexNumber(pos);
        }
        else if (c == '.' && pos + 1 < endOffset && isDigit(buffer.charAt(pos + 1))) {
            finish(scanExponent(scanDigits(pos + 1, 10)), FLOAT);
        }
        else if (isIdentifierStart(c)) {
            while (pos < endOffset && isIdentifierPart(buffer.charAt(pos))) pos++;
            String text = buffer.subSequence(tokenStart, pos).toString();
            IElementType keyword = KEYWORD_MAP.get(text);
            finish(pos, keyword != null ? keyword : IDENTIFIER);
        }
        else {
            lexSymbol(pos);
        }
    }

    private void finish(int end, IElementType type) {
        tokenEnd = end;
        tokenType = type;
    }

    private char charAt(int pos) {
        return pos < endOffset ? buffer.charAt(pos) : '\0';
    }

    private void lexComment(int pos) {
        if (charAt(pos + 1) == '*') {
            pos += 2;
            while (pos < endOffset) {
                if (buffer.charAt(pos) == '*' && charAt(pos + 1) == '#') {
                    finish(pos + 2, BLOCK_COMMENT);
                    return;
                }
                pos++;
            }
            finish(endOffset, BLOCK_COMMENT);
        }
        else {
            while (pos < endOffset && buffer.charAt(pos) != '\n') pos++;
            finish(pos, LINE_COMMENT);
        }
    }

    private void lexString(int pos) {
        pos++;
        while (pos < endOffset) {
            char c = buffer.charAt(pos);
            // a string ends at the end of the line (the compiler reports it as not terminated)
            if (c == '\n' || c == '\r') {
                finish(pos, STRING);
                return;
            }
            if (c == '\\') {
                if (charAt(pos + 1) == '\n') {
                    finish(pos + 1, STRING);
                    return;
                }
                pos += 2;
                continue;
            }
            if (c == '"') {
                finish(pos + 1, STRING);
                return;
            }
            pos++;
        }
        finish(endOffset, STRING);
    }

    private void lexNumber(int pos) {
        char c = buffer.charAt(pos);
        char next = charAt(pos + 1);
        if (c == '0' && (next == 'b' || next == 'B')) {
            finish(scanDigits(pos + 2, 2), INTEGER);
            return;
        }
        if (c == '0' && (next == 'o' || next == 'O')) {
            finish(scanDigits(pos + 2, 8), INTEGER);
            return;
        }
        if (c == '0' && (next == 'x' || next == 'X')) {
            finish(scanDigits(pos + 2, 16), INTEGER);
            return;
        }
        pos = scanDigits(pos, 10);
        if (charAt(pos) == '.') {
            finish(scanExponent(scanDigits(pos + 1, 10)), FLOAT);
            return;
        }
        int exponentEnd = scanExponent(pos);
        finish(exponentEnd, exponentEnd != pos ? FLOAT : INTEGER);
    }

    /** Scans an optional exponent (e3, E-5) at pos, returns the end of the number. */
    private int scanExponent(int pos) {
        char c = charAt(pos);
        if (c != 'e' && c != 'E') return pos;
        int p = pos + 1;
        if (charAt(p) == '+' || charAt(p) == '-') p++;
        if (!isDigit(charAt(p))) return pos;
        while (isDigit(charAt(p))) p++;
        return p;
    }

    private int scanDigits(int pos, int radix) {
        while (pos < endOffset) {
            char c = buffer.charAt(pos);
            if (c == '_' || Character.digit(c, radix) >= 0) {
                pos++;
            }
            else break;
        }
        return pos;
    }

    private void lexSymbol(int pos) {
        // longest match first: the longest symbol has four characters (">>>=")
        for (int len = Math.min(4, endOffset - pos); len > 0; len--) {
            IElementType type = SYMBOL_MAP.get(buffer.subSequence(pos, pos + len).toString());
            if (type != null) {
                finish(pos + len, type);
                return;
            }
        }
        finish(pos + 1, BAD_CHARACTER);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    public static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    public static boolean isIdentifierPart(char c) {
        // like the compiler: letters, digits and underscores
        return Character.isLetterOrDigit(c) || c == '_';
    }

    public static boolean isValidIdentifier(String name) {
        if (name == null || name.isEmpty() || !isIdentifierStart(name.charAt(0))) return false;
        for (int i = 0; i < name.length(); i++) {
            if (!isIdentifierPart(name.charAt(i))) return false;
        }
        return !KEYWORD_MAP.containsKey(name);
    }
}
