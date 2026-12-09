package com.tscript.intellij.project;

import com.intellij.extapi.psi.ASTWrapperPsiElement;
import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** One line of a project file: {@code <command> <argument>}. */
public class TsrtEntry extends ASTWrapperPsiElement {

    public TsrtEntry(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getCommandElement() {
        ASTNode node = getNode().findChildByType(TsrtTokenTypes.COMMAND);
        return node == null ? null : node.getPsi();
    }

    public @Nullable PsiElement getArgumentElement() {
        ASTNode node = getNode().findChildByType(TsrtTokenTypes.ARGUMENT);
        return node == null ? null : node.getPsi();
    }

    public @Nullable String getCommandText() {
        PsiElement command = getCommandElement();
        return command == null ? null : command.getText();
    }

    public @Nullable TsrtCommand getCommand() {
        return TsrtCommand.of(getCommandText());
    }

    public @Nullable String getArgumentText() {
        PsiElement argument = getArgumentElement();
        return argument == null ? null : argument.getText();
    }

    public @Nullable TextRange getArgumentRangeInElement() {
        PsiElement argument = getArgumentElement();
        return argument == null ? null : TextRange.from(argument.getStartOffsetInParent(), argument.getTextLength());
    }

    @Override
    public PsiReference @NotNull [] getReferences() {
        return TsrtReferences.create(this);
    }

    @Override
    public PsiReference getReference() {
        PsiReference[] references = getReferences();
        return references.length == 0 ? null : references[references.length - 1];
    }
}
