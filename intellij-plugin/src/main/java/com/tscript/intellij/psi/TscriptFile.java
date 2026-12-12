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

    /** The file of a package: {@code shapes/__init__.tscript} is the module {@code shapes}. */
    public static final String INIT_FILE_NAME = "__init__.tscript";

    /**
     * The documentation of the module: a block comment ({@code #* ... *#}) at the very top of the
     * file, unless it documents the declaration directly below it.
     */
    public @Nullable TscriptDocComment getModuleDocComment() {
        PsiElement first = getFirstChild();
        while (first instanceof com.intellij.psi.PsiWhiteSpace) first = first.getNextSibling();
        return first instanceof TscriptDocComment comment && comment.getOwner() == null ? comment : null;
    }

    /** An old {@code module} declaration (removed from the language: it is an error), or null. */
    public @Nullable TscriptModuleDeclaration getModuleDeclaration() {
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof TscriptModuleDeclaration module) return module;
        }
        return null;
    }

    /**
     * The name of the module: its path in the source directory or library root ({@code src/games/tetris.tscript} is
     * {@code games.tetris}, {@code src/games/__init__.tscript} is {@code games}), else the file name ({@code main.tscript}
     * is {@code main}), like the runtime names it. Null if neither is a valid module name.
     */
    public @Nullable String getModuleName() {
        String location = com.tscript.intellij.project.TscriptModuleLocations.moduleNameOf(getOriginalFile().getVirtualFile());
        return location != null ? location : defaultModuleName(getName());
    }

    /** A file name without the extension {@code .tscript} (other names unchanged). */
    public static @NotNull String withoutExtension(@NotNull String name) {
        return name.endsWith(".tscript") ? name.substring(0, name.length() - ".tscript".length()) : name;
    }

    /** Whether the file is a module (its location or file name is a module name). */
    public boolean isModule() {
        return getModuleName() != null;
    }

    /** The module name of a file that is in no source directory, see {@link com.tscript.compiler.tools.TscriptCompiler#defaultModuleName}. */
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
