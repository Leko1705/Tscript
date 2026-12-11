package com.tscript.intellij.run;

import com.intellij.execution.lineMarker.ExecutorAction;
import com.intellij.execution.lineMarker.RunLineMarkerContributor;
import com.intellij.icons.AllIcons;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.project.TsrtCommand;
import com.tscript.intellij.project.TsrtEntry;
import com.tscript.intellij.project.TsrtTokenTypes;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptModuleDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Run icons in the gutter of 'module x;' declarations and of the 'run' line of project files. */
public class TscriptRunLineMarkerContributor extends RunLineMarkerContributor {

    @Override
    public @Nullable Info getInfo(@NotNull PsiElement element) {
        var type = element.getNode().getElementType();
        if (type == TscriptTokenTypes.MODULE && element.getParent() instanceof TscriptModuleDeclaration
                && element.getContainingFile() instanceof TscriptFile file
                && TscriptRunConfigurationProducer.findProjectFileFor(file) != null) {
            return new Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0), e -> "Run Tscript project");
        }
        // a module named after its file: on its first code, if a project file runs it
        if (element.getContainingFile() instanceof TscriptFile file && file.hasImplicitModuleName()
                && element.getFirstChild() == null && element == firstCode(file)
                && TscriptRunConfigurationProducer.findProjectFileRunning(file) != null) {
            return new Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0), e -> "Run Tscript project");
        }
        // the entry point 'function __main__()' on the top level of a module
        if (type == TscriptTokenTypes.IDENTIFIER && "__main__".equals(element.getText())
                && element.getParent() instanceof com.tscript.intellij.psi.TscriptFunctionDeclaration function
                && function.getNameIdentifier() == element && function.getParent() instanceof TscriptFile file
                && TscriptRunConfigurationProducer.findProjectFileFor(file) != null) {
            return new Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0), e -> "Run Tscript project");
        }
        if (type == TsrtTokenTypes.COMMAND && element.getParent() instanceof TsrtEntry entry && entry.getCommand() == TsrtCommand.RUN) {
            return new Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0), e -> "Run Tscript project");
        }
        return null;
    }

    /** The first leaf of a file that is no white space or comment. */
    static @Nullable PsiElement firstCode(@NotNull PsiFile file) {
        PsiElement leaf = PsiTreeUtil.firstChild(file);
        while (leaf != null && (leaf instanceof PsiWhiteSpace || leaf instanceof PsiComment || leaf.getTextLength() == 0)) {
            leaf = PsiTreeUtil.nextLeaf(leaf);
        }
        return leaf;
    }
}
