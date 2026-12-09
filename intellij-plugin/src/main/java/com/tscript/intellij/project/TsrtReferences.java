package com.tscript.intellij.project;

import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFileSystemItem;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.psi.impl.source.resolve.reference.impl.providers.FileReferenceSet;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.lang.TscriptIcons;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/** References of project file entries: paths to directories and the boot module of 'run'. */
public final class TsrtReferences {

    private TsrtReferences() {
    }

    public static PsiReference @NotNull [] create(@NotNull TsrtEntry entry) {
        TsrtCommand command = entry.getCommand();
        TextRange range = entry.getArgumentRangeInElement();
        if (command == null || range == null) return PsiReference.EMPTY_ARRAY;
        if (command == TsrtCommand.RUN) {
            return new PsiReference[]{new ModuleReference(entry, range)};
        }
        if (command.path) {
            String path = entry.getArgumentText();
            if (path == null) return PsiReference.EMPTY_ARRAY;
            FileReferenceSet set = new FileReferenceSet(path, entry, range.getStartOffset(), null, true) {
                @Override
                public @NotNull Collection<PsiFileSystemItem> computeDefaultContexts() {
                    // relative paths are resolved against the working directory, which is the project directory
                    VirtualFile base = baseDirectory(entry);
                    if (base == null) return super.computeDefaultContexts();
                    PsiDirectory directory = PsiManager.getInstance(entry.getProject()).findDirectory(base);
                    return directory == null ? super.computeDefaultContexts() : List.of(directory);
                }

                @Override
                public boolean isSoft() {
                    return true;
                }
            };
            return set.getAllReferences();
        }
        return PsiReference.EMPTY_ARRAY;
    }

    /** The directory relative paths of a project file are resolved against. */
    public static @Nullable VirtualFile baseDirectory(@NotNull PsiElement element) {
        return ProjectUtil.guessProjectDir(element.getProject());
    }

    static final class ModuleReference extends PsiReferenceBase<TsrtEntry> {

        ModuleReference(@NotNull TsrtEntry element, @NotNull TextRange range) {
            super(element, range, true);
        }

        @Override
        public @Nullable PsiElement resolve() {
            String module = myElement.getArgumentText();
            return module == null ? null : TscriptModuleIndex.findModule(myElement.getProject(), module);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return TscriptModuleIndex.getAllModuleNames(myElement.getProject()).stream()
                    .map(name -> LookupElementBuilder.create(name).withIcon(TscriptIcons.MODULE))
                    .toArray();
        }

        @Override
        public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
            String old = myElement.getArgumentText();
            String name = newElementName;
            if (old != null && old.contains(".") && !newElementName.contains(".")) {
                name = old.substring(0, old.lastIndexOf('.') + 1) + newElementName;
            }
            return super.handleElementRename(name);
        }
    }
}
