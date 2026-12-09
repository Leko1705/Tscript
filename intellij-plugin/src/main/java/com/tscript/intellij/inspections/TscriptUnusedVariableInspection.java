package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.search.LocalSearchScope;
import com.intellij.psi.search.searches.ReferencesSearch;
import com.tscript.intellij.psi.TscriptPsiUtil;
import com.tscript.intellij.psi.TscriptVariable;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;

/** Reports local variables that are never used. */
public class TscriptUnusedVariableInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile()) || com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider.isDebuggerFragment(holder.getFile())) return PsiElementVisitor.EMPTY_VISITOR;
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (!(element instanceof TscriptVariable variable)) return;
                if (variable.isCatchVariable()) return;
                PsiElement scope = TscriptPsiUtil.getLocalScopeOwner(variable);
                PsiElement id = variable.getNameIdentifier();
                if (scope == null || id == null) return;
                if (ReferencesSearch.search(variable, new LocalSearchScope(scope)).findFirst() == null) {
                    holder.registerProblem(id, "Variable '" + variable.getName() + "' is never used", ProblemHighlightType.LIKE_UNUSED_SYMBOL);
                }
            }
        };
    }
}
