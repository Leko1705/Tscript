package com.tscript.intellij.annotator;

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.StartupActivity;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.*;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;

/**
 * Highlights the open files that include other files ({@code include "lib.tscript";}) again
 * when a Tscript file changes: their compiler errors depend on the included files (which the
 * compiler reads from the unsaved editor contents, see {@link TscriptCompilerAnnotator}).
 */
public class TscriptIncludeTracker implements StartupActivity.DumbAware {

    @Override
    public void runActivity(@NotNull Project project) {
        PsiManager.getInstance(project).addPsiTreeChangeListener(new PsiTreeChangeAdapter() {
            @Override
            public void childrenChanged(@NotNull PsiTreeChangeEvent event) {
                changed(project, event.getFile());
            }

            @Override
            public void childAdded(@NotNull PsiTreeChangeEvent event) {
                // a new file (event.getFile() is null) may be included by an open file
                changed(project, event.getFile() != null ? event.getFile()
                        : event.getChild() instanceof PsiFile file ? file : null);
            }

            @Override
            public void childRemoved(@NotNull PsiTreeChangeEvent event) {
                changed(project, event.getFile());
            }
        }, project);
    }

    private static void changed(Project project, PsiFile changed) {
        if (!(changed instanceof TscriptFile) || project.isDisposed()) return;
        PsiManager psiManager = PsiManager.getInstance(project);
        for (VirtualFile open : FileEditorManager.getInstance(project).getOpenFiles()) {
            if (open.equals(changed.getVirtualFile()) || !open.isValid()) continue;
            if (psiManager.findFile(open) instanceof TscriptFile file && !file.getIncludes().isEmpty()) {
                DaemonCodeAnalyzer.getInstance(project).restart(file);
            }
        }
    }
}
