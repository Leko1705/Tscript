package com.tscript.intellij.index;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.indexing.*;
import com.intellij.util.io.EnumeratorStringDescriptor;
import com.intellij.util.io.KeyDescriptor;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Maps module names (the path in the source directory, else the file name) to their files. */
public class TscriptModuleIndex extends ScalarIndexExtension<String> {

    public static final ID<String, Void> NAME = ID.create("tscript.module.names");

    @Override
    public @NotNull ID<String, Void> getName() {
        return NAME;
    }

    @Override
    public @NotNull DataIndexer<String, Void, FileContent> getIndexer() {
        return content -> {
            // named after the path in the source directory or library root
            // (src/games/tetris.tscript is module games.tetris, regex/__init__.tscript is module regex), else after the file
            String module = com.tscript.intellij.project.TscriptModuleLocations.moduleNameOf(content.getFile());
            if (module == null) module = TscriptFile.defaultModuleName(content.getFileName());
            return module == null ? Collections.emptyMap() : Collections.singletonMap(module, null);
        };
    }

    @Override
    public @NotNull KeyDescriptor<String> getKeyDescriptor() {
        return EnumeratorStringDescriptor.INSTANCE;
    }

    @Override
    public int getVersion() {
        return 5;
    }

    @Override
    public FileBasedIndex.@NotNull InputFilter getInputFilter() {
        return new DefaultFileTypeSpecificInputFilter(TscriptFileType.INSTANCE);
    }

    @Override
    public boolean dependsOnFileContent() {
        return true;
    }

    // ---------------------------------------------------------------------------- queries

    /**
     * The modules with the given name: their files.
     */
    public static @NotNull List<PsiElement> findModules(@NotNull Project project, @NotNull String name) {
        if (DumbService.isDumb(project)) return List.of();
        Collection<VirtualFile> files = FileBasedIndex.getInstance().getContainingFiles(NAME, name, GlobalSearchScope.allScope(project));
        List<PsiElement> result = new ArrayList<>();
        PsiManager manager = PsiManager.getInstance(project);
        for (VirtualFile file : files) {
            PsiFile psi = manager.findFile(file);
            if (psi instanceof TscriptFile tscriptFile && name.equals(tscriptFile.getModuleName())) {
                result.add(tscriptFile);
            }
        }
        result.sort(Comparator.comparing(m -> m.getContainingFile().getVirtualFile().getPath()));
        return result;
    }

    /** The module with the given name: its file. */
    public static @Nullable PsiElement findModule(@NotNull Project project, @NotNull String name) {
        List<PsiElement> modules = findModules(project, name);
        return modules.isEmpty() ? null : modules.get(0);
    }

    public static @NotNull Collection<String> getAllModuleNames(@NotNull Project project) {
        if (DumbService.isDumb(project)) return List.of();
        Set<String> result = new TreeSet<>();
        GlobalSearchScope scope = GlobalSearchScope.allScope(project);
        FileBasedIndex.getInstance().processAllKeys(NAME, key -> {
            if (!FileBasedIndex.getInstance().getContainingFiles(NAME, key, scope).isEmpty()) result.add(key);
            return true;
        }, project);
        return result;
    }
}
