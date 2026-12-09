package com.tscript.intellij.editor;

import com.intellij.lang.cacheBuilder.DefaultWordsScanner;
import com.intellij.lang.cacheBuilder.WordsScanner;
import com.intellij.lang.findUsages.FindUsagesProvider;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.TokenSet;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptNamedElement;
import com.tscript.intellij.psi.TscriptPsiUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TscriptFindUsagesProvider implements FindUsagesProvider {

    @Override
    public @Nullable WordsScanner getWordsScanner() {
        return new DefaultWordsScanner(new TscriptLexer(),
                TokenSet.create(TscriptTokenTypes.IDENTIFIER),
                TscriptTokenTypes.COMMENTS,
                TscriptTokenTypes.STRINGS);
    }

    @Override
    public boolean canFindUsagesFor(@NotNull PsiElement element) {
        return element instanceof TscriptNamedElement;
    }

    @Override
    public @Nullable String getHelpId(@NotNull PsiElement element) {
        return null;
    }

    @Override
    public @NotNull String getType(@NotNull PsiElement element) {
        return element instanceof TscriptNamedElement named ? named.getKindName() : "";
    }

    @Override
    public @NotNull String getDescriptiveName(@NotNull PsiElement element) {
        if (element instanceof TscriptNamedElement named) {
            String text = TscriptPsiUtil.getPresentableText(named);
            return text == null ? "" : text;
        }
        return "";
    }

    @Override
    public @NotNull String getNodeText(@NotNull PsiElement element, boolean useFullName) {
        return getDescriptiveName(element);
    }
}
