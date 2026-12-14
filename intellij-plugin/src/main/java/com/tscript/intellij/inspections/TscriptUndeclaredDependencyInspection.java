package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.tscript.intellij.project.TscriptAddDependencyFix;
import com.tscript.intellij.project.TscriptProjectDependencies;
import com.tscript.intellij.psi.TscriptImportSegment;
import org.jetbrains.annotations.NotNull;

/**
 * Reports imports of installed packages that the project does not declare in [dependencies] of
 * its {@code tscript.toml}: they work here (e.g. installed globally with {@code tscript install -g}),
 * but not on another machine, and {@code tscript install} removes them from the packages of the
 * project. The quick fix adds them (with the source and version that is installed).
 */
public class TscriptUndeclaredDependencyInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        TscriptProjectDependencies dependencies = TscriptProjectDependencies.of(holder.getFile());
        if (dependencies == null) return PsiElementVisitor.EMPTY_VISITOR;
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (!(element instanceof TscriptImportSegment segment) || segment.getPath().indexOf(segment) != 0) return;
                PsiReference reference = segment.getReference();
                PsiElement resolved = reference == null ? null : reference.resolve();
                PsiFile file = resolved == null ? null : resolved instanceof PsiFile f ? f : resolved.getContainingFile();
                VirtualFile module = file == null ? null : file.getVirtualFile();
                if (module == null || !module.isInLocalFileSystem()) return;
                TscriptProjectDependencies.Dependency dependency;
                try {
                    dependency = dependencies.undeclared(segment.getName(), module.toNioPath());
                }
                catch (UnsupportedOperationException e) {
                    return;
                }
                if (dependency == null) return;
                holder.registerProblem(segment, "Package '" + segment.getName() + "' is not declared in [dependencies] of "
                                + com.tscript.projectfile.ProjectFile.FILE_NAME,
                        ProblemHighlightType.WARNING, new TscriptAddDependencyFix(dependencies.projectFile(), dependency));
            }
        };
    }
}
