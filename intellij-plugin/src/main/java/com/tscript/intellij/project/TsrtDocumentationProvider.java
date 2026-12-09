package com.tscript.intellij.project;

import com.intellij.lang.documentation.AbstractDocumentationProvider;
import com.intellij.openapi.editor.Editor;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Documentation of project file commands. */
public class TsrtDocumentationProvider extends AbstractDocumentationProvider {

    @Override
    public @Nullable PsiElement getCustomDocumentationElement(@NotNull Editor editor, @NotNull PsiFile file,
                                                              @Nullable PsiElement contextElement, int targetOffset) {
        if (contextElement != null && contextElement.getNode().getElementType() == TsrtTokenTypes.COMMAND) return contextElement;
        return null;
    }

    @Override
    public @Nullable String generateDoc(PsiElement element, @Nullable PsiElement originalElement) {
        if (element == null || element.getNode() == null || element.getNode().getElementType() != TsrtTokenTypes.COMMAND) return null;
        TsrtCommand command = TsrtCommand.of(element.getText());
        if (command == null) return null;
        return "<b>" + command.keyword + "</b><br>" + command.description
                + (command.repeatable ? "<br><i>May be given multiple times.</i>" : "");
    }
}
