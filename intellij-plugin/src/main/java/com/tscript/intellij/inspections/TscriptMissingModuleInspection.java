package com.tscript.intellij.inspections;

import com.intellij.codeInspection.*;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.openapi.util.io.FileUtilRt;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A Tscript file is the module named after its path in the source directory, else after its file. Warns when neither is a
 * module name (e.g. {@code my-file.tscript}), so that the file can not be run or imported; the quick fix renames the file.
 */
public class TscriptMissingModuleInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @Nullable [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof TscriptFile tscriptFile) || TscriptBuiltins.isBuiltinsFile(file) || com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider.isDebuggerFragment(file)) return null;
        if (tscriptFile.getModuleName() != null || file.getTextLength() == 0) return null;
        PsiElement first = file.getFirstChild();
        if (first == null) return null;
        TextRange range = TextRange.from(0, Math.min(first.getTextLength(), Math.max(1, firstLineLength(file))));
        String suggested = suggestModuleName(file.getName());
        ProblemDescriptor descriptor = manager.createProblemDescriptor(file, range,
                "The file name '" + FileUtilRt.getNameWithoutExtension(file.getName())
                        + "' is no module name (letters, digits and '_'), so the file can not be run or imported",
                ProblemHighlightType.WARNING, isOnTheFly,
                new com.intellij.codeInsight.daemon.impl.quickfix.RenameFileFix(suggested + "." + FileUtilRt.getExtension(file.getName())));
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
}
