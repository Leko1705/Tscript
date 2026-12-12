package com.tscript.intellij.inspections;

import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptModuleDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Removes an old {@code module} declaration (removed from the language): the module is named after its location. */
public class RemoveModuleDeclarationFix implements IntentionAction {

    @Override
    public @NotNull String getText() {
        return "Remove the module declaration";
    }

    @Override
    public @NotNull String getFamilyName() {
        return getText();
    }

    @Override
    public boolean isAvailable(@NotNull Project project, @Nullable Editor editor, @Nullable PsiFile file) {
        return file instanceof TscriptFile tscriptFile && tscriptFile.getModuleDeclaration() != null;
    }

    @Override
    public void invoke(@NotNull Project project, @Nullable Editor editor, @Nullable PsiFile file) {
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

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
