package com.tscript.intellij.run;

import com.intellij.execution.lineMarker.ExecutorAction;
import com.intellij.execution.lineMarker.RunLineMarkerContributor;
import com.intellij.icons.AllIcons;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.project.TscriptProjectFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.toml.lang.psi.TomlKey;
import org.toml.lang.psi.TomlKeySegment;
import org.toml.lang.psi.TomlKeyValue;
import org.toml.lang.psi.TomlTable;

/** A run icon at {@code main} of [run] in a {@code tscript.toml}. */
public class TscriptTomlRunLineMarkerContributor extends RunLineMarkerContributor {

    @Override
    public @Nullable Info getInfo(@NotNull PsiElement element) {
        if (element.getFirstChild() != null || !"main".equals(element.getText())) return null;
        if (!(element.getParent() instanceof TomlKeySegment segment) || !(segment.getParent() instanceof TomlKey key)) return null;
        if (key.getSegments().size() != 1 || !(key.getParent() instanceof TomlKeyValue keyValue)) return null;
        if (!(keyValue.getParent() instanceof TomlTable table) || table.getHeader() == null || table.getHeader().getKey() == null
                || !"run".equals(table.getHeader().getKey().getText())) return null;
        PsiFile file = element.getContainingFile();
        if (file == null || !TscriptProjectFiles.isToml(file.getVirtualFile())) return null;
        return new Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0), e -> "Run Tscript project");
    }
}
