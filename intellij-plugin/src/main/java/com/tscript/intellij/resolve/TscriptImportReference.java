package com.tscript.intellij.resolve;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.psi.impl.source.resolve.ResolveCache;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;

/**
 * Resolves a segment of an import path. The longest prefix of the path that names a module
 * (declared with {@code module <name>;}) is the module, the remaining segments are members.
 */
public class TscriptImportReference extends PsiReferenceBase<TscriptImportSegment> {

    private static final ResolveCache.AbstractResolver<TscriptImportReference, PsiElement> RESOLVER =
            (ref, incompleteCode) -> ref.doResolve();

    public TscriptImportReference(@NotNull TscriptImportSegment element, @NotNull TextRange range) {
        super(element, range);
    }

    @Override
    public @Nullable PsiElement resolve() {
        return ResolveCache.getInstance(myElement.getProject()).resolveWithCaching(this, RESOLVER, false, false);
    }

    private @Nullable PsiElement doResolve() {
        List<TscriptImportSegment> path = myElement.getPath();
        int index = path.indexOf(myElement);
        if (index < 0) return null;

        // find the longest prefix that is a module name
        for (int end = path.size() - 1; end >= 0; end--) {
            String moduleName = join(path, end);
            PsiElement module = TscriptModuleIndex.findModule(myElement.getProject(), moduleName);
            if (module == null) continue;
            if (index <= end) return module;
            PsiElement current = module;
            for (int i = end + 1; i <= index && current != null; i++) {
                current = findMember(current, path.get(i).getName());
            }
            return current;
        }
        return null;
    }

    private static @Nullable PsiElement findMember(PsiElement container, String name) {
        PsiElement[] found = new PsiElement[1];
        TscriptResolveUtil.processMembers(container, (declaredName, declaration) -> {
            if (declaredName.equals(name)) {
                found[0] = declaration;
                return false;
            }
            return true;
        }, new HashSet<>(), true);
        return found[0];
    }

    private static String join(List<TscriptImportSegment> path, int end) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i <= end; i++) {
            if (i > 0) sb.append('.');
            sb.append(path.get(i).getName());
        }
        return sb.toString();
    }

    @Override
    public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
        // a module is renamed with its file: games/snake.tscript
        String name = com.tscript.intellij.psi.TscriptFile.withoutExtension(newElementName);
        name = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : name;
        return myElement.setName(name);
    }
}
