package com.tscript.intellij.inspections;

import com.intellij.codeInspection.*;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.util.io.FileUtilRt;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Every Tscript file that should be run or imported must start with {@code module <name>;}.
 */
public class TscriptMissingModuleInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @Nullable [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof TscriptFile tscriptFile) || TscriptBuiltins.isBuiltinsFile(file) || com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider.isDebuggerFragment(file)) return null;
        if (tscriptFile.getModuleDeclaration() != null || file.getTextLength() == 0) return null;
        PsiElement first = file.getFirstChild();
        if (first == null) return null;
        TextRange range = TextRange.from(0, Math.min(first.getTextLength(), Math.max(1, firstLineLength(file))));
        ProblemDescriptor descriptor = manager.createProblemDescriptor(file, range,
                "Missing module declaration: the file can not be run or imported", ProblemHighlightType.WARNING, isOnTheFly,
                new AddModuleDeclarationFix(suggestModuleName(file.getName())));
        return new ProblemDescriptor[]{descriptor};
    }

    private static int firstLineLength(PsiFile file) {
        String text = file.getText();
        int newline = text.indexOf('\n');
        return newline < 0 ? text.length() : newline;
    }

    public static @NotNull String suggestModuleName(@NotNull String fileName) {
        String base = FileUtilRt.getNameWithoutExtension(fileName);
        StringBuilder sb = new StringBuilder();
        for (char c : base.toCharArray()) {
            if (TscriptLexer.isIdentifierPart(c)) sb.append(c);
            else if (c == '.' || c == '-' || c == ' ') sb.append('_');
        }
        String name = sb.toString();
        return TscriptLexer.isValidIdentifier(name) ? name : "main";
    }

    public static final class AddModuleDeclarationFix implements LocalQuickFix {
        private final String moduleName;

        public AddModuleDeclarationFix(String moduleName) {
            this.moduleName = moduleName;
        }

        @Override
        public @NotNull String getName() {
            return "Add 'module " + moduleName + ";'";
        }

        @Override
        public @NotNull String getFamilyName() {
            return "Add module declaration";
        }

        @Override
        public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
            PsiFile file = descriptor.getPsiElement().getContainingFile();
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            if (document == null) return;
            document.insertString(0, "module " + moduleName + ";\n\n");
            PsiDocumentManager.getInstance(project).commitDocument(document);
        }
    }
}
