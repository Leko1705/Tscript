package com.tscript.intellij.project;

import com.intellij.extapi.psi.PsiFileBase;
import com.intellij.lang.ASTNode;
import com.intellij.lang.ParserDefinition;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.PsiParser;
import com.intellij.lexer.Lexer;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.project.Project;
import com.intellij.psi.FileViewProvider;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;

public class TsrtParserDefinition implements ParserDefinition {

    @Override
    public @NotNull Lexer createLexer(Project project) {
        return new TsrtLexer();
    }

    @Override
    public @NotNull PsiParser createParser(Project project) {
        return (root, builder) -> {
            PsiBuilder.Marker file = builder.mark();
            while (!builder.eof()) {
                if (builder.getTokenType() == TsrtTokenTypes.COMMAND) {
                    PsiBuilder.Marker entry = builder.mark();
                    builder.advanceLexer();
                    if (builder.getTokenType() == TsrtTokenTypes.ARGUMENT) builder.advanceLexer();
                    entry.done(TsrtTokenTypes.ENTRY);
                }
                else builder.advanceLexer();
            }
            file.done(root);
            return builder.getTreeBuilt();
        };
    }

    @Override
    public @NotNull IFileElementType getFileNodeType() {
        return TsrtTokenTypes.FILE;
    }

    @Override
    public @NotNull TokenSet getWhitespaceTokens() {
        return TsrtTokenTypes.WHITESPACES;
    }

    @Override
    public @NotNull TokenSet getCommentTokens() {
        return TsrtTokenTypes.COMMENTS;
    }

    @Override
    public @NotNull TokenSet getStringLiteralElements() {
        return TokenSet.EMPTY;
    }

    @Override
    public @NotNull PsiElement createElement(ASTNode node) {
        return new TsrtEntry(node);
    }

    @Override
    public @NotNull PsiFile createFile(@NotNull FileViewProvider viewProvider) {
        return new TsrtFile(viewProvider);
    }

    public static class TsrtFile extends PsiFileBase {
        public TsrtFile(@NotNull FileViewProvider viewProvider) {
            super(viewProvider, TsrtLanguage.INSTANCE);
        }

        @Override
        public @NotNull FileType getFileType() {
            return TsrtFileType.INSTANCE;
        }

        public java.util.List<TsrtEntry> getEntries() {
            return com.intellij.psi.util.PsiTreeUtil.getChildrenOfTypeAsList(this, TsrtEntry.class);
        }

        /** The value of the first entry with the given command, or null. */
        public String getValue(TsrtCommand command) {
            for (TsrtEntry entry : getEntries()) {
                if (entry.getCommand() == command) return entry.getArgumentText();
            }
            return null;
        }

        @Override
        public String toString() {
            return "Tscript project file";
        }
    }
}
