package com.tscript.intellij.lang;

import com.intellij.ide.IconProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.actions.TscriptNewModules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

/** Shows a folder with an {@code __init__.tscript} (a Tscript package) with the package icon, like a Python package. */
public class TscriptPackageIconProvider extends IconProvider implements DumbAware {

    @Override
    public @Nullable Icon getIcon(@NotNull PsiElement element, int flags) {
        if (!(element instanceof PsiDirectory directory)) return null;
        VirtualFile init = directory.getVirtualFile().findChild(TscriptNewModules.INIT + TscriptNewModules.EXTENSION);
        return init != null && !init.isDirectory() ? TscriptIcons.PACKAGE : null;
    }
}
