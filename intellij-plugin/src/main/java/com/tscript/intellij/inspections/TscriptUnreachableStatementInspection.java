package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reports the statement directly after a return, throw, break or continue statement (in the same
 * block) as never executed. Only that one statement is reported, not all statements that follow it.
 * Declarations (functions, classes, ...) are not executed in place, so they are not reported.
 */
public class TscriptUnreachableStatementInspection extends LocalInspectionTool {

    private static final TokenSet NOT_REPORTED = TokenSet.orSet(TscriptElementTypes.DECLARATIONS, TokenSet.create(
            TscriptElementTypes.CONSTRUCTOR_DECL, TscriptElementTypes.MODULE_DECL, TscriptElementTypes.IMPORT_STMT,
            TscriptElementTypes.FROM_IMPORT_STMT, TscriptElementTypes.INCLUDE_STMT, TscriptElementTypes.EMPTY_STMT));

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile()) || TscriptDebuggerEditorsProvider.isDebuggerFragment(holder.getFile())) {
            return PsiElementVisitor.EMPTY_VISITOR;
        }
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                IElementType type = element.getNode().getElementType();
                if (!TscriptElementTypes.STATEMENTS.contains(type) || NOT_REPORTED.contains(type)) return;
                PsiElement previous = previousSignificant(element);
                String jump = previous == null ? null : jumpKeyword(previous.getNode().getElementType());
                if (jump != null) {
                    holder.registerProblem(element, "Statement is never executed (it follows a " + jump + " statement)",
                            ProblemHighlightType.LIKE_UNUSED_SYMBOL);
                }
            }
        };
    }

    /** The keyword of a statement after which execution never continues with the next one, or null. */
    private static @Nullable String jumpKeyword(IElementType type) {
        if (type == TscriptElementTypes.RETURN_STMT) return "return";
        if (type == TscriptElementTypes.THROW_STMT) return "throw";
        if (type == TscriptElementTypes.BREAK_STMT) return "break";
        if (type == TscriptElementTypes.CONTINUE_STMT) return "continue";
        return null;
    }

    /** The previous sibling that is no white space or comment. */
    private static @Nullable PsiElement previousSignificant(PsiElement element) {
        PsiElement previous = element.getPrevSibling();
        while (previous instanceof PsiWhiteSpace || previous != null
                && (previous.getNode().getElementType() == TokenType.WHITE_SPACE
                || TscriptTokenTypes.COMMENTS.contains(previous.getNode().getElementType()))) {
            previous = previous.getPrevSibling();
        }
        return previous;
    }
}
