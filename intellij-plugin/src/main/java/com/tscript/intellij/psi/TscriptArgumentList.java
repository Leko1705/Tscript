package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class TscriptArgumentList extends TscriptPsiElement {

    public TscriptArgumentList(@NotNull ASTNode node) {
        super(node);
    }

    /** Positional arguments (expressions) and named arguments in order. */
    public @NotNull List<PsiElement> getArguments() {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            var type = child.getNode().getElementType();
            if (type == TscriptElementTypes.NAMED_ARGUMENT || TscriptElementTypes.EXPRESSIONS.contains(type)) {
                result.add(child);
            }
        }
        return result;
    }
}
