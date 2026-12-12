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

    /**
     * The name of the module: declared with {@code module <name>;}, or else named after the file
     * ({@code main.tscript} is module {@code main}, like the compiler does). Null if the file has
     * no declaration and its name is no valid module name.
     */
    public @Nullable String getModuleName() {
        TscriptModuleDeclaration module = getModuleDeclaration();
        if (module != null) return module.getName();
        // named after its path in the source directory or library root, else after the file
        String location = com.tscript.intellij.project.TscriptModuleLocations.moduleNameOf(getOriginalFile().getVirtualFile());
        return location != null ? location : defaultModuleName(getName());
    }

    /** Whether the module name comes from the file name (there is no {@code module} declaration). */
    public boolean hasImplicitModuleName() {
        return getModuleDeclaration() == null && getModuleName() != null;
    }

    /** The element that stands for the module: its declaration, or the file if the name is implicit. */
    public @NotNull PsiElement getModuleElement() {
        TscriptModuleDeclaration module = getModuleDeclaration();
        return module != null ? module : this;
    }

    /** The module name of a file without a {@code module} declaration, see {@link com.tscript.compiler.tools.TscriptCompiler#defaultModuleName}. */
    public static @Nullable String defaultModuleName(@NotNull String fileName) {
        return com.tscript.compiler.tools.TscriptCompiler.defaultModuleName(fileName);
    }

    public @NotNull List<TscriptImportStatement> getImports() {
        List<TscriptImportStatement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptImportStatement imp) result.add(imp);
        }
        return result;
    }

    public @NotNull List<TscriptIncludeStatement> getIncludes() {
        List<TscriptIncludeStatement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptIncludeStatement include) result.add(include);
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
