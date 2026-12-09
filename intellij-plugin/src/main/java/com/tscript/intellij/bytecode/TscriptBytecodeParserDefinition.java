package com.tscript.intellij.bytecode;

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
import com.intellij.psi.impl.source.tree.LeafPsiElement;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;

/** A flat tree of tokens: the readable bytecode is only highlighted, not analyzed. */
public class TscriptBytecodeParserDefinition implements ParserDefinition {

    @Override
    public @NotNull Lexer createLexer(Project project) {
        return new TscriptBytecodeLexer();
    }

    @Override
    public @NotNull PsiParser createParser(Project project) {
        return (root, builder) -> {
            PsiBuilder.Marker file = builder.mark();
            while (!builder.eof()) builder.advanceLexer();
            file.done(root);
            return builder.getTreeBuilt();
        };
    }

    @Override
    public @NotNull IFileElementType getFileNodeType() {
        return TscriptBytecodeTokenTypes.FILE;
    }

    @Override
    public @NotNull TokenSet getWhitespaceTokens() {
        return TscriptBytecodeTokenTypes.WHITESPACES;
    }

    @Override
    public @NotNull TokenSet getCommentTokens() {
        return TscriptBytecodeTokenTypes.COMMENTS;
    }

    @Override
    public @NotNull TokenSet getStringLiteralElements() {
        return TscriptBytecodeTokenTypes.STRINGS;
    }

    @Override
    public @NotNull PsiElement createElement(ASTNode node) {
        return new LeafPsiElement(node.getElementType(), node.getText());
    }

    @Override
    public @NotNull PsiFile createFile(@NotNull FileViewProvider viewProvider) {
        return new TscriptBytecodeFile(viewProvider);
    }

    public static class TscriptBytecodeFile extends PsiFileBase {
        public TscriptBytecodeFile(@NotNull FileViewProvider viewProvider) {
            super(viewProvider, TscriptBytecodeLanguage.INSTANCE);
        }

        @Override
        public @NotNull FileType getFileType() {
            return TscriptBytecodeFileType.INSTANCE;
        }

        @Override
        public String toString() {
            return "Tscript bytecode file";
        }
    }
}
