package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.TokenType;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.TscriptElementFactory;
import com.tscript.intellij.psi.TscriptPsiUtil;
import com.tscript.intellij.psi.TscriptVariable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Quick fixes that remove unused variables. */
public final class TscriptRemoveVariableFixes {

    private TscriptRemoveVariableFixes() {
    }

    private static @Nullable TscriptVariable variable(ProblemDescriptor descriptor) {
        PsiElement element = descriptor.getPsiElement();
        if (element instanceof TscriptVariable variable) return variable;
        return element != null && element.getParent() instanceof TscriptVariable variable ? variable : null;
    }

    private static boolean isWhiteSpace(@Nullable PsiElement element) {
        return element instanceof PsiWhiteSpace || element != null && element.getNode().getElementType() == TokenType.WHITE_SPACE;
    }

    private static @Nullable PsiElement nextNonWhiteSpace(PsiElement element) {
        PsiElement next = element.getNextSibling();
        while (isWhiteSpace(next)) next = next.getNextSibling();
        return next;
    }

    private static @Nullable PsiElement previousNonWhiteSpace(PsiElement element) {
        PsiElement previous = element.getPrevSibling();
        while (isWhiteSpace(previous)) previous = previous.getPrevSibling();
        return previous;
    }

    /** Deletes a statement together with the white space (the line break and indent) in front of it. */
    private static void deleteStatement(PsiElement statement) {
        PsiElement before = statement.getPrevSibling();
        if (isWhiteSpace(before) && before.getPrevSibling() != null) statement.getParent().deleteChildRange(before, statement);
        else statement.delete();
    }

    /** {@code for var i in 0:10 do} and {@code for i in 0:10 do} become {@code for 0:10 do}. */
    public static final class RemoveLoopVariable implements LocalQuickFix {

        @Override
        public @NotNull String getFamilyName() {
            return "Remove unused loop variable";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            TscriptVariable variable = variable(descriptor);
            if (variable == null || !variable.isLoopVariable()) return;
            PsiElement in = nextNonWhiteSpace(variable);
            if (in == null || in.getNode().getElementType() != TscriptTokenTypes.IN) return;
            PsiElement start = variable;
            PsiElement keyword = previousNonWhiteSpace(variable);
            if (keyword != null && (keyword.getNode().getElementType() == TscriptTokenTypes.VAR
                    || keyword.getNode().getElementType() == TscriptTokenTypes.CONST)) {
                start = keyword;
            }
            PsiElement end = isWhiteSpace(in.getNextSibling()) ? in.getNextSibling() : in;
            variable.getParent().deleteChildRange(start, end);
        }
    }

    /**
     * Removes an unused variable from its declaration (the whole statement if it declares
     * nothing else). With {@code keepInitializer}, the initializer stays as a statement of its own,
     * so its side effects (calls) still happen.
     */
    public static final class SafeDelete implements LocalQuickFix {

        private final boolean keepInitializer;

        public SafeDelete(boolean keepInitializer) {
            this.keepInitializer = keepInitializer;
        }

        @Override
        public @NotNull String getFamilyName() {
            return keepInitializer ? "Safe delete variable, keeping the side effects of its initializer" : "Safe delete variable";
        }

        @Override
        public @NotNull String getName() {
            return keepInitializer ? "Safe delete variable, keeping the side effects of its initializer" : "Safe delete variable";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            TscriptVariable variable = variable(descriptor);
            if (variable == null) return;
            PsiElement statement = variable.getParent();
            if (!TscriptPsiUtil.isOfType(statement, TscriptElementTypes.VAR_DECL_STMT)) return;

            boolean onlyOne = declaresOnlyOne(statement);
            PsiElement initializer = variable.getInitializer();
            if (keepInitializer && initializer != null) {
                // 'var x = f();' becomes 'f();' in front of the declaration
                PsiElement expressionStatement = createExpressionStatement(project, initializer.getText());
                if (expressionStatement != null) {
                    PsiElement container = statement.getParent();
                    PsiElement indent = statement.getPrevSibling();
                    container.addBefore(expressionStatement, statement);
                    if (onlyOne) {
                        statement.delete();
                        return;
                    }
                    if (isWhiteSpace(indent)) container.addBefore(indent.copy(), statement);
                }
            }

            if (onlyOne) {
                deleteStatement(statement);
                return;
            }
            // 'var a = 1, b = 2;': remove the variable and the comma next to it
            PsiElement next = nextNonWhiteSpace(variable);
            if (next != null && next.getNode().getElementType() == TscriptTokenTypes.COMMA) {
                PsiElement end = isWhiteSpace(next.getNextSibling()) ? next.getNextSibling() : next;
                statement.deleteChildRange(variable, end);
                return;
            }
            PsiElement previous = previousNonWhiteSpace(variable);
            if (previous != null && previous.getNode().getElementType() == TscriptTokenTypes.COMMA) {
                statement.deleteChildRange(previous, variable);
            }
        }

        private static boolean declaresOnlyOne(PsiElement statement) {
            int count = 0;
            for (PsiElement child = statement.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof TscriptVariable) count++;
            }
            return count == 1;
        }

        private static @Nullable PsiElement createExpressionStatement(Project project, String expression) {
            PsiElement first = TscriptElementFactory.createFile(project, expression + ";").getFirstChild();
            while (first != null && !TscriptPsiUtil.isOfType(first, TscriptElementTypes.EXPR_STMT)) first = first.getNextSibling();
            return first;
        }
    }
}
