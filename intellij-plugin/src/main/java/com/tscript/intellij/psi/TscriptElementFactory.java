package com.tscript.intellij.psi;

import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFileFactory;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;

public final class TscriptElementFactory {

    private TscriptElementFactory() {
    }

    public static @NotNull TscriptFile createFile(@NotNull Project project, @NotNull String text) {
        return (TscriptFile) PsiFileFactory.getInstance(project).createFileFromText("dummy.tscript", TscriptFileType.INSTANCE, text);
    }

    public static @NotNull PsiElement createIdentifier(@NotNull Project project, @NotNull String name) {
        if (!TscriptLexer.isValidIdentifier(name)) {
            throw new IncorrectOperationException("'" + name + "' is not a valid Tscript identifier");
        }
        TscriptFile file = createFile(project, "var " + name + ";");
        TscriptVariable variable = PsiTreeUtil.findChildOfType(file, TscriptVariable.class);
        PsiElement id = variable == null ? null : variable.getNameIdentifier();
        if (id == null || id.getNode().getElementType() != TscriptTokenTypes.IDENTIFIER) {
            throw new IncorrectOperationException("Can not create identifier " + name);
        }
        return id;
    }
}
