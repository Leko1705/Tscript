package com.tscript.intellij.project;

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

import static com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey;

public class TsrtSyntaxHighlighter extends SyntaxHighlighterBase {

    public static final TextAttributesKey COMMAND = createTextAttributesKey("TSRT_COMMAND", DefaultLanguageHighlighterColors.KEYWORD);
    public static final TextAttributesKey ARGUMENT = createTextAttributesKey("TSRT_ARGUMENT", DefaultLanguageHighlighterColors.STRING);
    public static final TextAttributesKey COMMENT = createTextAttributesKey("TSRT_COMMENT", DefaultLanguageHighlighterColors.LINE_COMMENT);

    @Override
    public @NotNull Lexer getHighlightingLexer() {
        return new TsrtLexer();
    }

    @Override
    public TextAttributesKey @NotNull [] getTokenHighlights(IElementType tokenType) {
        if (tokenType == TsrtTokenTypes.COMMAND) return pack(COMMAND);
        if (tokenType == TsrtTokenTypes.ARGUMENT) return pack(ARGUMENT);
        if (tokenType == TsrtTokenTypes.COMMENT) return pack(COMMENT);
        return TextAttributesKey.EMPTY_ARRAY;
    }

    public static class Factory extends SyntaxHighlighterFactory {
        @Override
        public @NotNull SyntaxHighlighter getSyntaxHighlighter(Project project, VirtualFile virtualFile) {
            return new TsrtSyntaxHighlighter();
        }
    }
}
