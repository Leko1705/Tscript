package com.tscript.intellij.actions;

import com.intellij.ide.fileTemplates.FileTemplate;
import com.intellij.ide.fileTemplates.FileTemplateManager;
import com.intellij.ide.fileTemplates.FileTemplateUtil;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtilRt;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.inspections.TscriptMissingModuleInspection;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.project.TscriptModuleLocations;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Creates new Tscript files and packages with a module declaration that fits their location (see
 * {@link TscriptModuleLocations}): a file in a source directory is named after its path in it ({@code src/games/tetris.tscript} is
 * {@code module games.tetris;}, {@code src/games/__init__.tscript} is {@code module games;}).
 */
public final class TscriptNewModules {

    /** The attribute of the file template with the module name. */
    public static final String MODULE_NAME = "MODULE_NAME";
    /** The file of a package's own module, without the extension. */
    public static final String INIT = TscriptLibraries.INIT;
    /** {@code .tscript} */
    public static final String EXTENSION = ".tscript";

    private TscriptNewModules() {
    }

    /**
     * The packages of a directory, e.g. {@code [games, levels]} for {@code src/games/levels}: its path in the source
     * directory of the enclosing project ({@code src} of its {@code tscript.toml}) or in a library root. Empty for the
     * source directory itself; null if the directory is in none of them.
     */
    public static @Nullable List<String> packagesOf(@NotNull VirtualFile directory) {
        return TscriptModuleLocations.packagesOf(directory);
    }

    /**
     * The name of the module of a new file in a directory: its path in the source directory if the directory is in
     * one and every folder on the way is a valid name, else {@code fallback}.
     * @param fileName the name of the file, with or without the extension; {@code __init__} is the package's own module
     */
    public static @NotNull String moduleName(@NotNull PsiDirectory directory, @NotNull String fileName, @NotNull String fallback) {
        String base = FileUtilRt.getNameWithoutExtension(fileName);
        if (!base.equals(INIT) && !isModuleSegment(base)) return fallback;
        List<String> packages = packagesOf(directory.getVirtualFile());
        if (packages == null) return fallback;
        List<String> segments = new ArrayList<>(packages);
        if (!base.equals(INIT)) segments.add(base);
        if (segments.isEmpty()) return fallback; // src/__init__.tscript names no module
        for (String segment : segments) {
            if (!isModuleSegment(segment)) return fallback;
        }
        return String.join(".", segments);
    }

    /**
     * The module name the location of an existing file gives it: its path in the source directory
     * ({@code src/games/tetris.tscript} is {@code games.tetris}, {@code src/games/__init__.tscript} is {@code games}),
     * or null if the file is in no source directory or its path names no module.
     */
    public static @Nullable String locationModuleName(@Nullable VirtualFile file) {
        if (file == null || !file.getName().endsWith(EXTENSION)) return null;
        return TscriptModuleLocations.moduleNameOf(file);
    }

    /** Whether a name can be one part of a module name. */
    public static boolean isModuleSegment(@Nullable String name) {
        return name != null && !name.equals(INIT) && TscriptLexer.isValidIdentifier(name);
    }

    /** The module name of a new file outside of a source directory: named after the file, see {@link TscriptMissingModuleInspection#suggestModuleName}. */
    public static @NotNull String fileModuleName(@NotNull String fileName) {
        String base = FileUtilRt.getNameWithoutExtension(fileName);
        return TscriptLexer.isValidIdentifier(base) ? base : TscriptMissingModuleInspection.suggestModuleName(fileName);
    }

    /**
     * Creates a file from a Tscript template in a write command, with the attribute {@link #MODULE_NAME}, and opens it.
     * @param subdirectories folders to create first (or to use, if they exist), the file goes into the last
     * @param fallbackModule the module name if the file is not in a source directory
     */
    public static @Nullable PsiFile create(@NotNull Project project, @NotNull PsiDirectory directory, @NotNull List<String> subdirectories,
                                           @NotNull String fileName, @NotNull FileTemplate template, @NotNull String fallbackModule) {
        PsiFile file;
        try {
            file = WriteCommandAction.writeCommandAction(project).withName("Create " + fileName).compute(() -> {
                PsiDirectory target = directory;
                for (String name : subdirectories) {
                    PsiDirectory sub = target.findSubdirectory(name);
                    target = sub != null ? sub : target.createSubdirectory(name);
                }
                Properties properties = FileTemplateManager.getInstance(project).getDefaultProperties();
                properties.setProperty(MODULE_NAME, moduleName(target, fileName, fallbackModule));
                PsiElement element = FileTemplateUtil.createFromTemplate(template, fileName, properties, target);
                return element instanceof PsiFile created ? created : element.getContainingFile();
            });
        }
        catch (IncorrectOperationException e) {
            throw e;
        }
        catch (Exception e) {
            throw new IncorrectOperationException(e.getMessage() != null ? e.getMessage() : e.toString(), (Throwable) e);
        }
        if (file != null && file.getVirtualFile() != null) {
            FileEditorManager.getInstance(project).openFile(file.getVirtualFile(), true);
        }
        return file;
    }
}
