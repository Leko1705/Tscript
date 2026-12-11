package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.search.LocalSearchScope;
import com.intellij.psi.search.searches.ReferencesSearch;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.TscriptCallExpression;
import com.tscript.intellij.psi.TscriptPsiUtil;
import com.tscript.intellij.psi.TscriptVariable;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Reports local variables that are never used, with quick fixes that remove them. */
public class TscriptUnusedVariableInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile()) || TscriptDebuggerEditorsProvider.isDebuggerFragment(holder.getFile())) {
            return PsiElementVisitor.EMPTY_VISITOR;
        }
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (!(element instanceof TscriptVariable variable)) return;
                if (variable.isCatchVariable()) return;
                PsiElement scope = TscriptPsiUtil.getLocalScopeOwner(variable);
                PsiElement id = variable.getNameIdentifier();
                if (scope == null || id == null) return;
                if (ReferencesSearch.search(variable, new LocalSearchScope(scope)).findFirst() == null
                        && TscriptPsiUtil.implicitCaptures(variable).isEmpty()) {
                    holder.registerProblem(id, "Variable '" + variable.getName() + "' is never used",
                            ProblemHighlightType.LIKE_UNUSED_SYMBOL, fixes(variable));
                }
            }
        };
    }

    private static LocalQuickFix[] fixes(TscriptVariable variable) {
        if (variable.isLoopVariable()) return new LocalQuickFix[]{new TscriptRemoveVariableFixes.RemoveLoopVariable()};
        if (!TscriptPsiUtil.isOfType(variable.getParent(), TscriptElementTypes.VAR_DECL_STMT)) return LocalQuickFix.EMPTY_ARRAY;
        List<LocalQuickFix> fixes = new ArrayList<>();
        PsiElement initializer = variable.getInitializer();
        if (initializer != null && hasSideEffects(initializer)) {
            fixes.add(new TscriptRemoveVariableFixes.SafeDelete(true));
            fixes.add(new TscriptRemoveVariableFixes.SafeDelete(false));
        }
        else {
            fixes.add(new TscriptRemoveVariableFixes.SafeDelete(false));
        }
        return fixes.toArray(LocalQuickFix[]::new);
    }

    /**
     * Whether evaluating the expression may do something besides computing a value: it calls a
     * function (also constructors) or assigns. The bodies of lambdas do not run when they are created.
     */
    static boolean hasSideEffects(PsiElement expression) {
        if (TscriptPsiUtil.isOfType(expression, TscriptElementTypes.LAMBDA_EXPR)) return false;
        if (expression instanceof TscriptCallExpression || TscriptPsiUtil.isOfType(expression, TscriptElementTypes.ASSIGN_EXPR)) {
            return true;
        }
        for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (hasSideEffects(child)) return true;
        }
        return false;
    }
}
