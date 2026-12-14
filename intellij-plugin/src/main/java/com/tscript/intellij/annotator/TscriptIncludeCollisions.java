package com.tscript.intellij.annotator;

import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptIncludeStatement;
import com.tscript.intellij.psi.TscriptNamedElement;
import com.tscript.intellij.psi.TscriptNamespaceDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Name collisions between the includes of a file: the compiler inserts the declarations of the
 * included files into the including file, so two includes must not declare the same name
 * ({@code 'f' already defined}). Namespaces of the same name are merged (as by the compiler's
 * {@code NamespaceMerger}): only their members must not collide.
 * <p>
 * As in the compiler, a file is included at most once: a file that several includes reach
 * (also indirectly) belongs to the first of them.
 */
public final class TscriptIncludeCollisions {

    private TscriptIncludeCollisions() {
    }

    /** The colliding names of an include, by the other include that declares them too. */
    public static @NotNull Map<TscriptIncludeStatement, Set<String>> of(@NotNull TscriptIncludeStatement include) {
        if (!(include.getContainingFile() instanceof TscriptFile file)) return Map.of();
        Map<TscriptIncludeStatement, Map<TscriptIncludeStatement, Set<String>>> all = CachedValuesManager.getCachedValue(file,
                () -> CachedValueProvider.Result.create(compute(file), PsiModificationTracker.MODIFICATION_COUNT));
        return all.getOrDefault(include, Map.of());
    }

    /**
     * The include of the file that includes the given file (also indirectly), or null.
     * @param path the absolute path of the included file
     */
    public static @Nullable TscriptIncludeStatement includeOf(@NotNull TscriptFile file, @Nullable String path) {
        if (path == null) return null;
        java.nio.file.Path wanted;
        try {
            wanted = java.nio.file.Path.of(path).toAbsolutePath().normalize();
        }
        catch (java.nio.file.InvalidPathException e) {
            return null;
        }
        Set<VirtualFile> included = new HashSet<>();
        VirtualFile self = file.getOriginalFile().getVirtualFile();
        if (self != null) included.add(self);
        for (TscriptIncludeStatement include : file.getIncludes()) {
            List<TscriptFile> files = new ArrayList<>();
            collectFiles(include.resolveFile(), included, files);
            for (TscriptFile includedFile : files) {
                VirtualFile virtualFile = includedFile.getOriginalFile().getVirtualFile();
                try {
                    if (virtualFile != null && java.nio.file.Path.of(virtualFile.getPath()).toAbsolutePath().normalize().equals(wanted))
                        return include;
                }
                catch (java.nio.file.InvalidPathException ignored) {
                }
            }
        }
        return null;
    }

    /** A name declared in a scope (the top level or a merged namespace) and the include that declares it. */
    private static final class Slot {
        final TscriptIncludeStatement owner;
        /** the members, if the name is a namespace (merged with the namespaces of the same name) */
        final Map<String, Slot> members;

        Slot(TscriptIncludeStatement owner, boolean isNamespace) {
            this.owner = owner;
            this.members = isNamespace ? new HashMap<>() : null;
        }
    }

    private static Map<TscriptIncludeStatement, Map<TscriptIncludeStatement, Set<String>>> compute(TscriptFile file) {
        List<TscriptIncludeStatement> includes = file.getIncludes();
        Map<TscriptIncludeStatement, Map<TscriptIncludeStatement, Set<String>>> result = new HashMap<>();
        if (includes.size() < 2) return result;

        Set<VirtualFile> included = new HashSet<>();
        VirtualFile self = file.getOriginalFile().getVirtualFile();
        if (self != null) included.add(self);
        Map<String, Slot> topLevel = new HashMap<>();
        for (TscriptIncludeStatement include : includes) {
            List<TscriptFile> files = new ArrayList<>();
            collectFiles(include.resolveFile(), included, files);
            for (TscriptFile includedFile : files) {
                for (TscriptNamedElement declaration : includedFile.getDeclarations()) {
                    declare(topLevel, declaration, include, "", result);
                }
            }
        }
        return result;
    }

    /** The file and the files it includes (also indirectly) that are not included yet. */
    private static void collectFiles(@Nullable TscriptFile file, Set<VirtualFile> included, List<TscriptFile> result) {
        if (file == null) return;
        VirtualFile virtualFile = file.getOriginalFile().getVirtualFile();
        if (virtualFile == null || !included.add(virtualFile)) return;
        result.add(file);
        for (TscriptIncludeStatement nested : file.getIncludes()) {
            collectFiles(nested.resolveFile(), included, result);
        }
    }

    private static void declare(Map<String, Slot> scope, TscriptNamedElement declaration, TscriptIncludeStatement owner,
                                String prefix, Map<TscriptIncludeStatement, Map<TscriptIncludeStatement, Set<String>>> result) {
        String name = declaration.getName();
        if (name == null) return;
        boolean isNamespace = declaration instanceof TscriptNamespaceDeclaration;
        Slot slot = scope.get(name);
        if (slot == null) {
            slot = new Slot(owner, isNamespace);
            scope.put(name, slot);
        }
        else if (slot.members == null || !isNamespace) {
            // a collision within one include is reported in the included file itself
            if (slot.owner != owner) {
                report(result, owner, slot.owner, prefix + name);
                report(result, slot.owner, owner, prefix + name);
            }
            return;
        }
        if (isNamespace) {
            for (TscriptNamedElement member : ((TscriptNamespaceDeclaration) declaration).getMembers()) {
                declare(slot.members, member, owner, prefix + name + ".", result);
            }
        }
    }

    private static void report(Map<TscriptIncludeStatement, Map<TscriptIncludeStatement, Set<String>>> result,
                               TscriptIncludeStatement include, TscriptIncludeStatement other, String name) {
        result.computeIfAbsent(include, k -> new LinkedHashMap<>())
                .computeIfAbsent(other, k -> new TreeSet<>())
                .add(name);
    }
}
