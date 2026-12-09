package com.tscript.intellij.markers;

import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiFile;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.PsiSearchHelper;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.psi.TscriptClassDeclaration;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;
import com.tscript.intellij.psi.TscriptMember;
import com.tscript.intellij.psi.TscriptNamedElement;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Finds the super and sub classes of classes and the methods that override each other. */
public final class TscriptInheritanceUtil {

    private TscriptInheritanceUtil() {
    }

    /** The classes that extend the class directly. */
    public static @NotNull List<TscriptClassDeclaration> findDirectSubclasses(@NotNull TscriptClassDeclaration cls) {
        return CachedValuesManager.getCachedValue(cls, () -> CachedValueProvider.Result.create(
                computeDirectSubclasses(cls), PsiModificationTracker.MODIFICATION_COUNT));
    }

    private static List<TscriptClassDeclaration> computeDirectSubclasses(TscriptClassDeclaration cls) {
        String name = cls.getName();
        if (name == null) return List.of();
        Project project = cls.getProject();
        Set<PsiFile> files = new LinkedHashSet<>();
        files.add(cls.getContainingFile());
        // a sub class names its super class: only files containing the name can have one
        PsiSearchHelper.getInstance(project).processAllFilesWithWord(name, GlobalSearchScope.allScope(project), file -> {
            if (file instanceof TscriptFile) files.add(file);
            return true;
        }, true);
        List<TscriptClassDeclaration> result = new ArrayList<>();
        for (PsiFile file : files) {
            for (TscriptClassDeclaration candidate : PsiTreeUtil.findChildrenOfType(file, TscriptClassDeclaration.class)) {
                if (candidate != cls && candidate.getSuperClassReference() != null
                        && cls.equals(candidate.getSuperClass())) {
                    result.add(candidate);
                }
            }
        }
        return result;
    }

    /** All classes that extend the class, directly or not. */
    public static @NotNull List<TscriptClassDeclaration> findAllSubclasses(@NotNull TscriptClassDeclaration cls) {
        Set<TscriptClassDeclaration> result = new LinkedHashSet<>();
        Deque<TscriptClassDeclaration> queue = new ArrayDeque<>(findDirectSubclasses(cls));
        while (!queue.isEmpty()) {
            TscriptClassDeclaration sub = queue.poll();
            if (sub == cls || !result.add(sub)) continue;
            queue.addAll(findDirectSubclasses(sub));
        }
        return new ArrayList<>(result);
    }

    /** Whether the function is a method that can be overridden (not static, not a constructor). */
    public static boolean isOverridable(@NotNull TscriptFunctionDeclaration function) {
        return function.isMethod() && !function.isStatic() && function.getName() != null;
    }

    /** The method of a super class that the method overrides. */
    public static @Nullable TscriptFunctionDeclaration findSuperMethod(@NotNull TscriptFunctionDeclaration method) {
        if (!isOverridable(method)) return null;
        TscriptClassDeclaration cls = TscriptMember.getContainingClass(method);
        if (cls == null) return null;
        Set<TscriptClassDeclaration> visited = new LinkedHashSet<>();
        visited.add(cls);
        for (TscriptClassDeclaration current = cls.getSuperClass(); current != null && visited.add(current); current = current.getSuperClass()) {
            if (TscriptBuiltins.isBuiltinsFile(current.getContainingFile())) return null;
            TscriptFunctionDeclaration declared = findDeclaredMethod(current, method.getName());
            if (declared != null) return declared;
        }
        return null;
    }

    /** The methods of sub classes that override the method, directly or not. */
    public static @NotNull List<TscriptFunctionDeclaration> findOverridingMethods(@NotNull TscriptFunctionDeclaration method) {
        if (!isOverridable(method)) return List.of();
        TscriptClassDeclaration cls = TscriptMember.getContainingClass(method);
        if (cls == null) return List.of();
        List<TscriptFunctionDeclaration> result = new ArrayList<>();
        for (TscriptClassDeclaration sub : findAllSubclasses(cls)) {
            TscriptFunctionDeclaration declared = findDeclaredMethod(sub, method.getName());
            // in a sub class, a method with the same name overrides it (directly or through another override)
            if (declared != null) result.add(declared);
        }
        return result;
    }

    private static @Nullable TscriptFunctionDeclaration findDeclaredMethod(TscriptClassDeclaration cls, String name) {
        for (TscriptNamedElement member : cls.getMembers()) {
            if (member instanceof TscriptFunctionDeclaration function && name.equals(function.getName()) && isOverridable(function)) {
                return function;
            }
        }
        return null;
    }

}
