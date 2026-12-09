package com.tscript.intellij.project;

import com.intellij.lexer.LexerBase;
import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lexer for project files: every line is {@code <command> <argument>}, lines starting with '#'
 * are comments (the runtime ignores unknown commands).
 */
public class TsrtLexer extends LexerBase {

    private static final int LINE_START = 0;
    private static final int AFTER_COMMAND = 1;

    private CharSequence buffer;
    private int end;
    private int tokenStart;
    private int tokenEnd;
    private int state;
    private int tokenState;
    private IElementType type;

    @Override
    public void start(@NotNull CharSequence buffer, int startOffset, int endOffset, int initialState) {
        this.buffer = buffer;
        this.end = endOffset;
        this.tokenEnd = startOffset;
        this.state = initialState;
        advance();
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
    public void advance() {
        tokenStart = tokenEnd;
        tokenState = state;
        if (tokenStart >= end) {
            type = null;
            return;
        }
        int pos = tokenStart;
        char c = buffer.charAt(pos);
        if (c == '\n') {
            pos++;
            while (pos < end && Character.isWhitespace(buffer.charAt(pos))) pos++;
            finish(pos, TsrtTokenTypes.WHITE_SPACE, LINE_START);
            return;
        }
        if (Character.isWhitespace(c)) {
            while (pos < end && Character.isWhitespace(buffer.charAt(pos)) && buffer.charAt(pos) != '\n') pos++;
            finish(pos, TsrtTokenTypes.WHITE_SPACE, state);
            return;
        }
        if (state == LINE_START && c == '#') {
            finish(lineEnd(pos), TsrtTokenTypes.COMMENT, LINE_START);
            return;
        }
        if (state == LINE_START) {
            while (pos < end && !Character.isWhitespace(buffer.charAt(pos))) pos++;
            finish(pos, TsrtTokenTypes.COMMAND, AFTER_COMMAND);
            return;
        }
        // the argument is the rest of the line without trailing whitespace
        int lineEnd = lineEnd(pos);
        int argEnd = lineEnd;
        while (argEnd > pos && Character.isWhitespace(buffer.charAt(argEnd - 1))) argEnd--;
        finish(argEnd, TsrtTokenTypes.ARGUMENT, AFTER_COMMAND);
    }

    private int lineEnd(int pos) {
        while (pos < end && buffer.charAt(pos) != '\n') pos++;
        return pos;
    }

    private void finish(int tokenEnd, IElementType type, int newState) {
        this.tokenEnd = tokenEnd;
        this.type = type;
        this.state = newState;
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
