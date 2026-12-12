package com.tscript.intellij.inspections;

import com.intellij.codeInspection.*;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.actions.TscriptNewModules;
import com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptModuleDeclaration;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A file in a source directory ({@code src} of the {@code tscript.toml}, or a library root) is the module its path
 * names: {@code src/games/tetris.tscript} is {@code games.tetris}, {@code src/games/__init__.tscript} is
 * {@code games}. Warns when its {@code module} declaration names another module, e.g. after the file was moved: the
 * runtime warns about that too (and a library root does not compile it).
 */
public class TscriptModuleLocationInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @Nullable [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof TscriptFile tscriptFile) || TscriptBuiltins.isBuiltinsFile(file)
                || TscriptDebuggerEditorsProvider.isDebuggerFragment(file) || file.getTextLength() == 0) return null;
        String expected = TscriptNewModules.locationModuleName(file.getOriginalFile().getVirtualFile());
        if (expected == null) return null;

        // without a declaration the module is named after its location: only a declaration can name another module
        TscriptModuleDeclaration declaration = tscriptFile.getModuleDeclaration();
        if (declaration == null) return null;
        String declared = declaration.getName();
        List<PsiElement> segments = declaration.getNameSegments();
        if (declared == null || segments.isEmpty() || declared.equals(expected)) return null;
        TextRange range = new TextRange(segments.get(0).getTextRange().getStartOffset(),
                segments.get(segments.size() - 1).getTextRange().getEndOffset());
        return new ProblemDescriptor[]{manager.createProblemDescriptor(file, range,
                "Module '" + declared + "' does not match the location of the file, which makes it module '" + expected
                        + "' (the declaration can also be removed)",
                ProblemHighlightType.WARNING, isOnTheFly, new ChangeModuleNameFix(expected), new RemoveModuleDeclarationFix())};
    }

    /** Replaces the name of the module declaration. */
    public static final class ChangeModuleNameFix implements LocalQuickFix {
        private final String moduleName;

        public ChangeModuleNameFix(String moduleName) {
            this.moduleName = moduleName;
        }

        @Override
        public @NotNull String getName() {
            return "Change to 'module " + moduleName + ";'";
        }

        @Override
        public @NotNull String getFamilyName() {
            return "Change module declaration to match the location";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiFile file = descriptor.getPsiElement().getContainingFile();
            if (!(file instanceof TscriptFile tscriptFile)) return;
            TscriptModuleDeclaration declaration = tscriptFile.getModuleDeclaration();
            if (declaration == null) return;
            List<PsiElement> segments = declaration.getNameSegments();
            if (segments.isEmpty()) return;
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            if (document == null) return;
            document.replaceString(segments.get(0).getTextRange().getStartOffset(),
                    segments.get(segments.size() - 1).getTextRange().getEndOffset(), moduleName);
            PsiDocumentManager.getInstance(project).commitDocument(document);
        }
    }

    /** Removes the module declaration: the file is named after its location. */
    public static final class RemoveModuleDeclarationFix implements LocalQuickFix {

        @Override
        public @NotNull String getName() {
            return "Remove the module declaration";
        }

        @Override
        public @NotNull String getFamilyName() {
            return getName();
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiFile file = descriptor.getPsiElement().getContainingFile();
            if (!(file instanceof TscriptFile tscriptFile)) return;
            TscriptModuleDeclaration declaration = tscriptFile.getModuleDeclaration();
            if (declaration == null) return;
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            if (document == null) return;
            int start = declaration.getTextRange().getStartOffset();
            int end = declaration.getTextRange().getEndOffset();
            CharSequence text = document.getCharsSequence();
            // with the line breaks after it
            while (end < text.length() && (text.charAt(end) == '\n' || text.charAt(end) == '\r')) end++;
            document.deleteString(start, end);
            PsiDocumentManager.getInstance(project).commitDocument(document);
        }
    }
}
