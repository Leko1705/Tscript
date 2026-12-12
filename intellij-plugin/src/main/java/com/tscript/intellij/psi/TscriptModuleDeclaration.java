package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code module a.b;}: module declarations were removed from the language (a module is named after its path in the
 * source directory). The parser still recognizes them, so that an old file gets an error with a quick fix that removes
 * the line, see {@link com.tscript.intellij.annotator.TscriptAnnotator}.
 */
public class TscriptModuleDeclaration extends TscriptPsiElement {

    /** The error of a module declaration, the same as the compiler's. */
    public static final String REMOVED = com.tscript.compiler.impl.parse.TscriptParser.MODULE_DECLARATION_REMOVED;

    public TscriptModuleDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    public @NotNull List<PsiElement> getNameSegments() {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptTokenTypes.IDENTIFIER) result.add(child);
        }
        return result;
    }
}
