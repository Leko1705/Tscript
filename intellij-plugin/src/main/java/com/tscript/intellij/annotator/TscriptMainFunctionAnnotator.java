package com.tscript.intellij.annotator;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;
import com.tscript.intellij.psi.TscriptVariable;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A module with a {@code function __main__()} on its top level runs that function instead of its
 * top level statements: the statements (also 'use' directives) and the initializers of global
 * variables are not executed. They are marked as warnings.
 */
public class TscriptMainFunctionAnnotator implements Annotator {

    /** Top level elements that are executed (or need no execution) with a __main__ function. */
    private static final TokenSet DEFINITIONS = TokenSet.create(
            TscriptElementTypes.FUNCTION_DECL, TscriptElementTypes.CLASS_DECL, TscriptElementTypes.ENUM_DECL,
            TscriptElementTypes.NAMESPACE_DECL, TscriptElementTypes.MODULE_DECL, TscriptElementTypes.IMPORT_STMT,
            TscriptElementTypes.FROM_IMPORT_STMT, TscriptElementTypes.INCLUDE_STMT, TscriptElementTypes.EMPTY_STMT);

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        if (!(element.getParent() instanceof TscriptFile file) || TscriptBuiltins.isBuiltinsFile(file)) return;
        IElementType type = element.getNode().getElementType();
        if (!TscriptElementTypes.STATEMENTS.contains(type) || DEFINITIONS.contains(type)) return;
        if (findMainFunction(file) == null) return;

        if (type == TscriptElementTypes.VAR_DECL_STMT) {
            for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof TscriptVariable variable && variable.getInitializer() != null) {
                    holder.newAnnotation(HighlightSeverity.WARNING, "The initializer is not executed: the module has a __main__ function"
                            + " (the variable is null)").range(variable.getInitializer()).create();
                }
            }
            return;
        }
        holder.newAnnotation(HighlightSeverity.WARNING, "The statement is not executed: the module has a __main__ function")
                .range(element).create();
    }

    /** The __main__ function on the top level of the file, or null. */
    public static @Nullable TscriptFunctionDeclaration findMainFunction(@NotNull PsiFile file) {
        for (PsiElement child = file.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptFunctionDeclaration function && "__main__".equals(function.getName())) return function;
        }
        return null;
    }
}
