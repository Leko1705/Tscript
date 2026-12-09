package com.tscript.intellij.index;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.util.indexing.*;
import com.intellij.util.io.EnumeratorStringDescriptor;
import com.intellij.util.io.KeyDescriptor;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Names of all non local declarations (top level declarations, class/namespace/enum members)
 * of Tscript files. Used by "Go to Symbol" and "Go to Class".
 */
public class TscriptSymbolIndex extends ScalarIndexExtension<String> {

    public static final ID<String, Void> NAME = ID.create("tscript.symbol.names");

    @Override
    public @NotNull ID<String, Void> getName() {
        return NAME;
    }

    @Override
    public @NotNull DataIndexer<String, Void, FileContent> getIndexer() {
        return content -> {
            PsiFile file = content.getPsiFile();
            if (!(file instanceof TscriptFile tscriptFile)) return Collections.emptyMap();
            Map<String, Void> result = new HashMap<>();
            for (TscriptNamedElement element : collectSymbols(tscriptFile)) {
                if (element.getName() != null) result.put(element.getName(), null);
            }
            return result;
        };
    }

    /** All declarations of a file that are visible outside of functions. */
    public static @NotNull List<TscriptNamedElement> collectSymbols(@NotNull TscriptFile file) {
        List<TscriptNamedElement> result = new ArrayList<>();
        Deque<TscriptNamedElement> queue = new ArrayDeque<>(file.getDeclarations());
        while (!queue.isEmpty()) {
            TscriptNamedElement element = queue.poll();
            result.add(element);
            if (element instanceof TscriptTypeDeclaration type) queue.addAll(type.getMembers());
        }
        return result;
    }

    @Override
    public @NotNull KeyDescriptor<String> getKeyDescriptor() {
        return EnumeratorStringDescriptor.INSTANCE;
    }

    @Override
    public int getVersion() {
        return 1;
    }

    @Override
    public FileBasedIndex.@NotNull InputFilter getInputFilter() {
        return new DefaultFileTypeSpecificInputFilter(TscriptFileType.INSTANCE);
    }

    @Override
    public boolean dependsOnFileContent() {
        return true;
    }

    public static boolean isSymbol(PsiElement element) {
        return element instanceof TscriptNamedElement && !(element instanceof TscriptParameter)
                && TscriptPsiUtil.getLocalScopeOwner(element) == null;
    }
}
