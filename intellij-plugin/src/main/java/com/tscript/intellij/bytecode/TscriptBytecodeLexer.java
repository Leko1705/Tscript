package com.tscript.intellij.bytecode;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.tree.IElementType;
import com.tscript.runtime.core.Opcode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static com.tscript.intellij.bytecode.TscriptBytecodeTokenTypes.*;

/**
 * Lexer for the readable bytecode ({@code ReadableTscriptBytecode}). The format is line based:
 * <pre>
 * module-name: test                       header line
 * 0 sum stack=3, locals=1, params=[x]     function (or class: '3 Thread: -1 {')
 * 	0 NEW_LINE 3                           instruction
 * 	4 STRING "text"                        constant pool entry
 * 		0 x [2, 18)                        local variable
 * </pre>
 */
public class TscriptBytecodeLexer extends LexerBase {

    private static final Set<String> OPCODES = Arrays.stream(Opcode.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> MODIFIERS = Set.of("PUBLIC", "PROTECTED", "PRIVATE", "static", "const", "var",
            "abstract", "native", "virtual", "immutable");

    static final int LINE_START = 0;
    private static final int INDENTED = 1;
    private static final int TOP_AFTER_INDEX = 2;
    private static final int INDENTED_AFTER_INDEX = 3;
    private static final int REST = 4;
    private static final int HEADER_VALUE_STATE = 5;
    private static final int STRING_VALUE = 6;

    private CharSequence buffer;
    private int end;
    private int tokenStart;
    private int tokenEnd;
    private int state;
    private int tokenState;
    private IElementType type;

    public static boolean isOpcode(String word) {
        return OPCODES.contains(word);
    }

    @Override
    public void start(@NotNull CharSequence buffer, int startOffset, int endOffset, int initialState) {
        this.buffer = buffer;
        this.end = endOffset;
        this.tokenEnd = startOffset;
        this.state = initialState;
        advance();
    }

    @Override
    public void advance() {
        tokenStart = tokenEnd;
        tokenState = state;
        if (tokenStart >= end) {
            type = null;
            return;
        }
        int pos = tokenStart;
        char c = buffer.charAt(pos);
        if (c == '\n' || c == '\r') {
            while (pos < end && (buffer.charAt(pos) == '\n' || buffer.charAt(pos) == '\r')) pos++;
            finish(pos, WHITE_SPACE, LINE_START);
            return;
        }
        if (c == ' ' || c == '\t') {
            while (pos < end && (buffer.charAt(pos) == ' ' || buffer.charAt(pos) == '\t')) pos++;
            finish(pos, WHITE_SPACE, state == LINE_START ? INDENTED : state);
            return;
        }
        switch (state) {
            case LINE_START, INDENTED -> lineStart(pos, state == LINE_START);
            case TOP_AFTER_INDEX -> {
                // the name of a function or class, up to ':' of a class header
                int nameEnd = pos;
                while (nameEnd < end && !Character.isWhitespace(buffer.charAt(nameEnd)) && buffer.charAt(nameEnd) != ':') nameEnd++;
                if (nameEnd == pos) rest(pos);
                else finish(nameEnd, DECLARATION, REST);
            }
            case INDENTED_AFTER_INDEX -> {
                if (isWordStart(c)) {
                    int wordEnd = wordEnd(pos);
                    String word = buffer.subSequence(pos, wordEnd).toString();
                    if (isOpcode(word)) finish(wordEnd, OPCODE, REST);
                    else if (isUpperCase(word)) finish(wordEnd, POOL_TAG, word.equals("STRING") ? STRING_VALUE : REST);
                    else finish(wordEnd, IDENTIFIER, REST);
                }
                else rest(pos);
            }
            case HEADER_VALUE_STATE -> {
                int lineEnd = lineEnd(pos);
                boolean number = true;
                for (int i = pos; i < lineEnd; i++) {
                    char d = buffer.charAt(i);
                    if (!Character.isLetterOrDigit(d) || (i > pos + 1 && !isHexDigit(d))) number = false;
                }
                number &= Character.isDigit(c);
                finish(lineEnd, number ? NUMBER : HEADER_VALUE, REST);
            }
            case STRING_VALUE -> {
                if (c == '"') {
                    // strings are written without escapes: they end at a quote at the end of a line
                    // that is followed by the next entry (or the end of the constant pool)
                    int i = pos + 1;
                    while (i < end && !(buffer.charAt(i) == '"' && endsEntry(i + 1))) i++;
                    finish(Math.min(end, i + 1), STRING, REST);
                }
                else rest(pos);
            }
            default -> rest(pos);
        }
    }

    private void lineStart(int pos, boolean topLevel) {
        char c = buffer.charAt(pos);
        if (Character.isDigit(c)) {
            int i = pos;
            while (i < end && Character.isDigit(buffer.charAt(i))) i++;
            finish(i, NUMBER, topLevel ? TOP_AFTER_INDEX : INDENTED_AFTER_INDEX);
            return;
        }
        if (Character.isLetter(c)) {
            int i = pos;
            while (i < end && (Character.isLetterOrDigit(buffer.charAt(i)) || buffer.charAt(i) == '-' || buffer.charAt(i) == '_')) i++;
            if (i < end && buffer.charAt(i) == ':') {
                finish(i + 1, SECTION, topLevel ? HEADER_VALUE_STATE : REST);
                return;
            }
        }
        if (c == '-' && pos + 1 < end && buffer.charAt(pos + 1) == '-') {
            finish(lineEnd(pos), COMMENT, REST);
            return;
        }
        rest(pos);
    }

    /** Tokens anywhere in a line. */
    private void rest(int pos) {
        char c = buffer.charAt(pos);
        if (Character.isDigit(c) || (c == '-' && pos + 1 < end && Character.isDigit(buffer.charAt(pos + 1)))) {
            int i = pos + 1;
            if (c == '0' && i < end && (buffer.charAt(i) == 'x' || buffer.charAt(i) == 'X')) {
                i++;
                while (i < end && isHexDigit(buffer.charAt(i))) i++;
            }
            else {
                while (i < end && (Character.isDigit(buffer.charAt(i)) || buffer.charAt(i) == '.'
                        || buffer.charAt(i) == 'E' || buffer.charAt(i) == 'e')) i++;
            }
            finish(i, NUMBER, REST);
            return;
        }
        if (isWordStart(c)) {
            int i = wordEnd(pos);
            String word = buffer.subSequence(pos, i).toString();
            if (i < end && buffer.charAt(i) == '<') {
                int close = i;
                while (close < end && buffer.charAt(close) != '>' && buffer.charAt(close) != '\n') close++;
                if (close < end && buffer.charAt(close) == '>') {
                    finish(close + 1, BUILTIN, REST);
                    return;
                }
            }
            if (i < end && (buffer.charAt(i) == '=' || buffer.charAt(i) == ':')) finish(i, ATTRIBUTE, REST);
            else if (MODIFIERS.contains(word)) finish(i, MODIFIER, REST);
            else if (isOpcode(word)) finish(i, OPCODE, REST);
            else finish(i, IDENTIFIER, REST);
            return;
        }
        if (c == '"') {
            int i = pos + 1;
            while (i < end && buffer.charAt(i) != '"' && buffer.charAt(i) != '\n') i++;
            finish(i < end && buffer.charAt(i) == '"' ? i + 1 : i, STRING, REST);
            return;
        }
        IElementType punctuation = switch (c) {
            case '(', ')' -> PARENTHESIS;
            case '[', ']' -> BRACKET;
            case '{', '}' -> BRACE;
            case ',' -> COMMA;
            case '=', ':' -> OPERATOR;
            default -> null;
        };
        if (punctuation != null) {
            finish(pos + 1, punctuation, REST);
            return;
        }
        int i = pos + 1;
        while (i < end && !Character.isWhitespace(buffer.charAt(i)) && !isWordStart(buffer.charAt(i))) i++;
        finish(i, IDENTIFIER, REST);
    }

    /** Whether the line ends at {@code pos} and the next line is another entry, an empty line or the end. */
    private boolean endsEntry(int pos) {
        if (pos >= end) return true;
        char c = buffer.charAt(pos);
        if (c == '\r' && pos + 1 < end && buffer.charAt(pos + 1) == '\n') pos++;
        else if (c != '\n' && c != '\r') return false;
        pos++;
        if (pos >= end || buffer.charAt(pos) == '\n' || buffer.charAt(pos) == '\r') return true;
        return buffer.charAt(pos) == '\t' && pos + 1 < end && Character.isDigit(buffer.charAt(pos + 1));
    }

    private static boolean isWordStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private int wordEnd(int pos) {
        int i = pos;
        while (i < end) {
            char c = buffer.charAt(i);
            // '#' for the compiler's own globals (the flags of use directives: use#0)
            if (Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '@' || c == '#'
                    || (c == '.' && i + 1 < end && isWordStart(buffer.charAt(i + 1)))) i++;
            else break;
        }
        return i;
    }

    private static boolean isUpperCase(String word) {
        for (char c : word.toCharArray()) {
            if (Character.isLowerCase(c)) return false;
        }
        return true;
    }

    private static boolean isHexDigit(char c) {
        return Character.digit(c, 16) >= 0;
    }

    private int lineEnd(int pos) {
        while (pos < end && buffer.charAt(pos) != '\n' && buffer.charAt(pos) != '\r') pos++;
        return pos;
    }

    private void finish(int tokenEnd, IElementType type, int newState) {
        this.tokenEnd = Math.max(tokenEnd, tokenStart + 1);
        this.type = type;
        this.state = newState;
    }

    @Override
    public int getState() {
        return tokenState;
    }

    @Override
    public @Nullable IElementType getTokenType() {
        return type;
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
        return end;
    }
}
