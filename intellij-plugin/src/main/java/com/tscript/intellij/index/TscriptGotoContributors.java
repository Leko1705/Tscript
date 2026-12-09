package com.tscript.intellij.index;

import com.intellij.navigation.ChooseByNameContributorEx;
import com.intellij.navigation.NavigationItem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.Processor;
import com.intellij.util.indexing.FileBasedIndex;
import com.intellij.util.indexing.FindSymbolParameters;
import com.intellij.util.indexing.IdFilter;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptNamedElement;
import com.tscript.intellij.psi.TscriptTypeDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/** "Go to Symbol" and "Go to Class" for Tscript declarations. */
public final class TscriptGotoContributors {

    private TscriptGotoContributors() {
    }

    abstract static class Base implements ChooseByNameContributorEx {

        abstract boolean accept(TscriptNamedElement element);

        @Override
        public void processNames(@NotNull Processor<? super String> processor, @NotNull GlobalSearchScope scope, @Nullable IdFilter filter) {
            FileBasedIndex.getInstance().processAllKeys(TscriptSymbolIndex.NAME, processor, scope, filter);
        }

        @Override
        public void processElementsWithName(@NotNull String name, @NotNull Processor<? super NavigationItem> processor,
                                            @NotNull FindSymbolParameters parameters) {
            GlobalSearchScope scope = parameters.getSearchScope();
            Collection<VirtualFile> files = FileBasedIndex.getInstance().getContainingFiles(TscriptSymbolIndex.NAME, name, scope);
            PsiManager manager = PsiManager.getInstance(parameters.getProject());
            for (VirtualFile file : files) {
                PsiFile psi = manager.findFile(file);
                if (!(psi instanceof TscriptFile tscriptFile)) continue;
                for (TscriptNamedElement element : TscriptSymbolIndex.collectSymbols(tscriptFile)) {
                    if (name.equals(element.getName()) && accept(element) && element instanceof NavigationItem item) {
                        if (!processor.process(item)) return;
                    }
                }
            }
        }
    }

    public static final class Symbols extends Base {
        @Override
        boolean accept(TscriptNamedElement element) {
            return true;
        }
    }

    public static final class Classes extends Base {
        @Override
        boolean accept(TscriptNamedElement element) {
            return element instanceof TscriptTypeDeclaration;
        }
    }
}
