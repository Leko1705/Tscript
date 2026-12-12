package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * A type hint {@code : Integer | threading.Thread | null} of a parameter, a variable or the result of a
 * function. The alternatives are references to types (or the literal null). {@code Any} allows
 * every type. Hints only matter for the type analysis of the IDE.
 */
public class TscriptTypeHint extends TscriptPsiElement {

    public static final String ANY = "Any";

    public TscriptTypeHint(@NotNull ASTNode node) {
        super(node);
    }

    /** The type names (references) and null literals of the union. */
    public @NotNull List<PsiElement> getAlternatives() {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            var type = child.getNode().getElementType();
            if (type == TscriptElementTypes.REFERENCE_EXPR || type == TscriptElementTypes.LITERAL_EXPR) result.add(child);
        }
        return result;
    }

    /** The hint as written, without the colon: {@code Integer | Null}. */
    public @NotNull String getPresentableText() {
        StringJoiner joiner = new StringJoiner(" | ");
        for (PsiElement alternative : getAlternatives()) joiner.add(alternative.getText());
        return joiner.toString();
    }

    /** The type hint that is a direct child of the element, or null. */
    public static @Nullable TscriptTypeHint of(@Nullable PsiElement owner) {
        if (owner == null) return null;
        for (PsiElement child = owner.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptTypeHint hint) return hint;
        }
        return null;
    }

    /** Whether the element is (part of) a type name of a type hint. */
    public static boolean isInTypeHint(@Nullable PsiElement element) {
        for (PsiElement e = element; e != null && !(e instanceof com.intellij.psi.PsiFile); e = e.getParent()) {
            if (e instanceof TscriptTypeHint) return true;
            if (!(e instanceof TscriptReferenceExpression) && e != element) return false;
        }
        return false;
    }
}
