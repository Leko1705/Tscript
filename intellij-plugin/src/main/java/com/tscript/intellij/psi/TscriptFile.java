package com.tscript.intellij.psi;

import com.intellij.extapi.psi.PsiFileBase;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.psi.FileViewProvider;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.lang.TscriptLanguage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class TscriptFile extends PsiFileBase {

    public TscriptFile(@NotNull FileViewProvider viewProvider) {
        super(viewProvider, TscriptLanguage.INSTANCE);
    }

    @Override
    public @NotNull FileType getFileType() {
        return TscriptFileType.INSTANCE;
    }

    public @Nullable TscriptModuleDeclaration getModuleDeclaration() {
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptModuleDeclaration module) return module;
        }
        return null;
    }

    /** The module name declared with {@code module <name>;}, or null. */
    public @Nullable String getModuleName() {
        TscriptModuleDeclaration module = getModuleDeclaration();
        return module == null ? null : module.getName();
    }

    public @NotNull List<TscriptImportStatement> getImports() {
        List<TscriptImportStatement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptImportStatement imp) result.add(imp);
        }
        return result;
    }

    /** Top level declarations: functions, classes, enums, namespaces and global variables. */
    public @NotNull List<TscriptNamedElement> getDeclarations() {
        List<TscriptNamedElement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            TscriptPsiUtil.collectDeclarations(child, result);
        }
        return result;
    }

    @Override
    public String toString() {
        return "Tscript file";
    }
}
