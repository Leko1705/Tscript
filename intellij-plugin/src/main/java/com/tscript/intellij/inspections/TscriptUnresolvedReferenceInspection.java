package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiReference;
import com.tscript.intellij.project.TscriptAddDependencyFix;
import com.tscript.intellij.project.TscriptProjectDependencies;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Reports names that can not be resolved. */
public class TscriptUnresolvedReferenceInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile()) || com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider.isDebuggerFragment(holder.getFile())) return PsiElementVisitor.EMPTY_VISITOR;
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (element instanceof TscriptReferenceExpression || element instanceof TscriptSuperExpression
                        || element instanceof TscriptNamedArgument) {
                    check(element, holder);
                }
                else if (element instanceof TscriptImportSegment segment) {
                    checkImport(segment, holder);
                }
            }
        };
    }

    private static void check(PsiElement element, ProblemsHolder holder) {
        if (com.tscript.intellij.web.TscriptWebModeSettings.isWebDictionaryKey(element)) return;
        PsiReference reference = element.getReference();
        if (reference == null || reference.isSoft() || reference.resolve() != null) return;
        String name = reference.getCanonicalText();
        if (TscriptTypeHint.isInTypeHint(element)) {
            // 'Any' is no declared type; other types of hints may be loaded at runtime
            if (TscriptTypeHint.ANY.equals(name) && ((TscriptReferenceExpression) element).getQualifier() == null) return;
            holder.registerProblem(element, "Unknown type '" + name + "'", ProblemHighlightType.WEAK_WARNING, reference.getRangeInElement());
            return;
        }
        String message;
        // member accesses are resolved at runtime: the compiler accepts them, so they are only warnings
        ProblemHighlightType type = ProblemHighlightType.LIKE_UNKNOWN_SYMBOL;
        if (element instanceof TscriptNamedArgument) message = "Unknown parameter '" + name + "'";
        else if (element instanceof TscriptSuperExpression) message = "Can not find '" + name + "' in the super classes";
        else if (((TscriptReferenceExpression) element).getQualifier() != null) {
            message = "Can not find member '" + name + "'";
            type = ProblemHighlightType.WARNING;
        }
        else message = "Can not find symbol '" + name + "'";
        holder.registerProblem(element, message, type, reference.getRangeInElement());
    }

    private static void checkImport(TscriptImportSegment segment, ProblemsHolder holder) {
        PsiReference reference = segment.getReference();
        if (reference == null || reference.resolve() != null) return;
        List<TscriptImportSegment> path = segment.getPath();
        int index = path.indexOf(segment);
        // only report the first unresolved segment
        if (index > 0) {
            PsiReference previous = path.get(index - 1).getReference();
            if (previous == null || previous.resolve() == null) return;
        }
        String message = index == 0 ? "Can not find module '" + segment.getName() + "'" : "Can not find '" + segment.getName() + "'";
        // a package of the registry: the quick fix adds it to tscript.toml and installs it
        TscriptProjectDependencies dependencies = index == 0 ? TscriptProjectDependencies.of(holder.getFile()) : null;
        TscriptProjectDependencies.Dependency dependency = dependencies == null ? null : dependencies.fromRegistry(segment.getName());
        if (dependencies != null && dependencies.installed().contains(segment.getName())
                && com.tscript.library.TscriptLibraries.home() != null) {
            message += " (a dependency of " + com.tscript.projectfile.ProjectFile.FILE_NAME + " that is not installed)";
            holder.registerProblem(segment, message, ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                    new com.tscript.intellij.project.TscriptInstallPackagesFix(dependencies.projectFile()));
            return;
        }
        if (dependency != null) {
            message += " (the registry has the package '" + segment.getName() + "')";
            holder.registerProblem(segment, message, ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                    new TscriptAddDependencyFix(dependencies.projectFile(), dependency));
            return;
        }
        holder.registerProblem(segment, message, ProblemHighlightType.LIKE_UNKNOWN_SYMBOL);
    }
}
