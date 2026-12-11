package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.TokenType;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptVariable;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.intellij.types.TscriptFieldInitialization;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reports field initializers whose value is never used because the constructor always assigns
 * the field before anything can read it ({@code var size = null;} and {@code this.size = 2;} as a
 * statement of the constructor), with a quick fix that removes the initializer.
 */
public class TscriptRedundantFieldInitializerInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile()) || TscriptDebuggerEditorsProvider.isDebuggerFragment(holder.getFile())) {
            return PsiElementVisitor.EMPTY_VISITOR;
        }
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (!(element instanceof TscriptVariable field) || !TscriptFieldInitialization.isInitializerOverwritten(field)) return;
                PsiElement assign = assignToken(field);
                PsiElement initializer = field.getInitializer();
                if (assign == null || initializer == null) return;
                TextRange range = new TextRange(assign.getStartOffsetInParent(),
                        initializer.getStartOffsetInParent() + initializer.getTextLength());
                holder.registerProblem(field, "Initial value of field '" + field.getName()
                                + "' is never used: the constructor always assigns the field",
                        ProblemHighlightType.LIKE_UNUSED_SYMBOL, range, new RemoveInitializer());
            }
        };
    }

    private static @Nullable PsiElement assignToken(TscriptVariable field) {
        for (PsiElement child = field.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptTokenTypes.EQ_ASSIGN) return child;
        }
        return null;
    }

    private static boolean isWhiteSpace(@Nullable PsiElement element) {
        return element instanceof PsiWhiteSpace || element != null && element.getNode().getElementType() == TokenType.WHITE_SPACE;
    }

    /** {@code var size = null;} becomes {@code var size;}. */
    static final class RemoveInitializer implements LocalQuickFix {

        @Override
        public @NotNull String getFamilyName() {
            return "Remove redundant initial value";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            if (!(descriptor.getPsiElement() instanceof TscriptVariable field)) return;
            PsiElement assign = assignToken(field);
            PsiElement initializer = field.getInitializer();
            if (assign == null || initializer == null) return;
            PsiElement start = assign;
            while (isWhiteSpace(start.getPrevSibling())) start = start.getPrevSibling();
            field.deleteChildRange(start, initializer);
        }
    }
}
