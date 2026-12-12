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
 * The module of a file in a source directory ({@code src} of the {@code tscript.toml}, a library root or a folder
 * named {@code src}) should be named after its path in it: {@code src/games/tetris.tscript} is
 * {@code module games.tetris;}, {@code src/games/__init__.tscript} is {@code module games;}. Warns when the declared
 * module (or, without a declaration, the file name) is another one, e.g. after the file was moved.
 */
public class TscriptModuleLocationInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @Nullable [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof TscriptFile tscriptFile) || TscriptBuiltins.isBuiltinsFile(file)
                || TscriptDebuggerEditorsProvider.isDebuggerFragment(file) || file.getTextLength() == 0) return null;
        String expected = TscriptNewModules.locationModuleName(file.getOriginalFile().getVirtualFile());
        if (expected == null) return null;

        TscriptModuleDeclaration declaration = tscriptFile.getModuleDeclaration();
        if (declaration != null) {
            String declared = declaration.getName();
            List<PsiElement> segments = declaration.getNameSegments();
            if (declared == null || segments.isEmpty() || declared.equals(expected)) return null;
            TextRange range = new TextRange(segments.get(0).getTextRange().getStartOffset(),
                    segments.get(segments.size() - 1).getTextRange().getEndOffset());
            return new ProblemDescriptor[]{manager.createProblemDescriptor(file, range,
                    "Module '" + declared + "' does not match the location of the file, which makes it module '" + expected + "'",
                    ProblemHighlightType.WARNING, isOnTheFly, new ChangeModuleNameFix(expected))};
        }

        // without a declaration, the module is named after the file (the missing module inspection warns if it can not be)
        String implicit = tscriptFile.getModuleName();
        if (implicit == null || implicit.equals(expected)) return null;
        PsiElement first = file.getFirstChild();
        if (first == null) return null;
        String text = file.getText();
        int newline = text.indexOf('\n');
        TextRange range = TextRange.from(0, Math.max(1, Math.min(first.getTextLength(), newline < 0 ? text.length() : newline)));
        return new ProblemDescriptor[]{manager.createProblemDescriptor(file, range,
                "Without a module declaration the file is module '" + implicit + "', but its location makes it module '" + expected + "'",
                ProblemHighlightType.WARNING, isOnTheFly, new TscriptMissingModuleInspection.AddModuleDeclarationFix(expected))};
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
}
