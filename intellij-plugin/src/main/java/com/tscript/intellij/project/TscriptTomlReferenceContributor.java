package com.tscript.intellij.project;

import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.openapi.util.TextRange;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.psi.PsiReferenceContributor;
import com.intellij.psi.PsiReferenceProvider;
import com.intellij.psi.PsiReferenceRegistrar;
import com.intellij.util.IncorrectOperationException;
import com.intellij.util.ProcessingContext;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.toml.lang.psi.TomlKey;
import org.toml.lang.psi.TomlKeySegment;
import org.toml.lang.psi.TomlKeyValue;
import org.toml.lang.psi.TomlLiteral;
import org.toml.lang.psi.TomlTable;

/**
 * References in a {@code tscript.toml}: {@code main} of [run] refers to the module it runs
 * (navigation, completion, and renaming the module updates it); the paths ({@code src},
 * {@code natives}, {@code path} of a dependency, {@code out}, {@code inspection}, {@code roots})
 * refer to their files and directories, relative to the project file; the name of a dependency
 * ({@code easel = "0.1"}, {@code [dependencies.easel]}) refers to its module, once it is installed.
 */
public class TscriptTomlReferenceContributor extends PsiReferenceContributor {

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        registrar.registerReferenceProvider(PlatformPatterns.psiElement(TomlLiteral.class), new PsiReferenceProvider() {
            @Override
            public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element, @NotNull ProcessingContext context) {
                boolean main = isMainModule(element);
                if (!main && !isPath(element)) return PsiReference.EMPTY_ARRAY;
                TextRange range = valueRange(element.getText());
                if (range == null) return PsiReference.EMPTY_ARRAY;
                if (main) return new PsiReference[]{new ModuleReference(element, range)};
                return pathReferences(element, range);
            }
        });
        registrar.registerReferenceProvider(PlatformPatterns.psiElement(TomlKeySegment.class), new PsiReferenceProvider() {
            @Override
            public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element, @NotNull ProcessingContext context) {
                if (!isDependencyName(element)) return PsiReference.EMPTY_ARRAY;
                return new PsiReference[]{new DependencyReference((TomlKeySegment) element)};
            }
        });
    }

    /** Whether the element is the name of a dependency: {@code easel} of {@code easel = "0.1"} in [dependencies] or of [dependencies.easel]. */
    static boolean isDependencyName(@NotNull PsiElement element) {
        if (!(element instanceof TomlKeySegment segment) || !(segment.getParent() instanceof TomlKey key)) return false;
        PsiFile file = element.getContainingFile();
        if (file == null || !TscriptProjectFiles.FILE_NAME.equals(file.getName())) return false;
        java.util.List<TomlKeySegment> segments = key.getSegments();
        if (key.getParent() instanceof TomlKeyValue keyValue) {
            // easel = "0.1" in [dependencies]
            return segments.size() == 1 && keyValue.getParent() instanceof TomlTable table && "dependencies".equals(header(table));
        }
        // [dependencies.easel]
        return key.getParent() instanceof org.toml.lang.psi.TomlTableHeader && segments.size() == 2 && segments.get(1) == segment
                && "dependencies".equals(segments.get(0).getName());
    }

    /** Whether the element is the value of {@code main} of [run] in a {@code tscript.toml}. */
    static boolean isMainModule(@NotNull PsiElement element) {
        if (!(element instanceof TomlLiteral) || !(element.getParent() instanceof TomlKeyValue keyValue)) return false;
        TomlKey key = keyValue.getKey();
        if (key == null || key.getSegments().size() != 1 || !"main".equals(key.getText())) return false;
        if (!(keyValue.getParent() instanceof TomlTable table) || table.getHeader() == null || table.getHeader().getKey() == null
                || !"run".equals(table.getHeader().getKey().getText())) return false;
        PsiFile file = element.getContainingFile();
        return file != null && TscriptProjectFiles.FILE_NAME.equals(file.getName());
    }

    /** the keys of paths in their tables */
    private static final java.util.Map<String, java.util.Set<String>> PATHS = java.util.Map.of(
            "package", java.util.Set.of("src", "natives"),
            "build", java.util.Set.of("out", "inspection", "roots"));

    /**
     * Whether the element is a path of a {@code tscript.toml}: a string (or a string of an array)
     * of a path key, or {@code path} of a dependency ({@code x = { path = ".." }},
     * {@code [dependencies.x]}).
     */
    static boolean isPath(@NotNull PsiElement element) {
        if (!(element instanceof TomlLiteral)) return false;
        PsiElement parent = element.getParent();
        if (parent instanceof org.toml.lang.psi.TomlArray) parent = parent.getParent();
        if (!(parent instanceof TomlKeyValue keyValue) || keyValue.getKey() == null) return false;
        PsiFile file = element.getContainingFile();
        if (file == null || !TscriptProjectFiles.FILE_NAME.equals(file.getName())) return false;
        String key = keyValue.getKey().getText();
        PsiElement owner = keyValue.getParent();
        if (owner instanceof org.toml.lang.psi.TomlInlineTable inline) {
            // mylib = { path = "../mylib" } in [dependencies]
            return key.equals("path") && element.getParent() == keyValue && inline.getParent() instanceof TomlKeyValue dependency
                    && dependency.getParent() instanceof TomlTable table && "dependencies".equals(header(table));
        }
        if (!(owner instanceof TomlTable table)) return false;
        String header = header(table);
        if (header == null) return false;
        if (header.startsWith("dependencies.")) return key.equals("path") && element.getParent() == keyValue;
        java.util.Set<String> keys = PATHS.get(header);
        return keys != null && keys.contains(key);
    }

    private static @Nullable String header(@NotNull TomlTable table) {
        return table.getHeader() == null || table.getHeader().getKey() == null ? null : table.getHeader().getKey().getText();
    }

    /** References of the parts of a path, relative to the directory of the project file. */
    private static PsiReference @NotNull [] pathReferences(@NotNull PsiElement element, @NotNull TextRange range) {
        String path = range.substring(element.getText());
        if (path.isEmpty()) return PsiReference.EMPTY_ARRAY;
        com.intellij.psi.PsiDirectory directory = element.getContainingFile().getOriginalFile().getContainingDirectory();
        var set = new com.intellij.psi.impl.source.resolve.reference.impl.providers.FileReferenceSet(
                path, element, range.getStartOffset(), null, true) {
            @Override
            public @NotNull java.util.Collection<com.intellij.psi.PsiFileSystemItem> computeDefaultContexts() {
                return directory == null ? super.computeDefaultContexts() : java.util.List.of(directory);
            }

            @Override
            public boolean isSoft() {
                // out and inspection need not exist yet; the annotator reports missing sources
                return true;
            }

            @Override
            public boolean isAbsolutePathReference() {
                return new java.io.File(path).isAbsolute();
            }
        };
        return set.getAllReferences();
    }

    /** The text in the quotes of a one-line string ("main" or 'main'), or null. */
    private static @Nullable TextRange valueRange(@NotNull String text) {
        if (text.length() < 2 || text.startsWith("\"\"\"") || text.startsWith("'''")) return null;
        char quote = text.charAt(0);
        if ((quote != '"' && quote != '\'') || text.charAt(text.length() - 1) != quote) return null;
        return new TextRange(1, text.length() - 1);
    }

    /** The name of a dependency: the module of the package ({@code __init__.tscript}), preferably the one installed into the project. */
    static final class DependencyReference extends PsiReferenceBase<TomlKeySegment> {

        DependencyReference(@NotNull TomlKeySegment element) {
            super(element, new TextRange(0, element.getTextLength()), true);
        }

        @Override
        public @Nullable PsiElement resolve() {
            String name = myElement.getName();
            if (name == null || name.isEmpty()) return null;
            java.util.List<PsiElement> modules = TscriptModuleIndex.findModules(myElement.getProject(), name);
            if (modules.isEmpty()) return null;
            com.intellij.openapi.vfs.VirtualFile toml = myElement.getContainingFile().getOriginalFile().getVirtualFile();
            com.intellij.openapi.vfs.VirtualFile packages = toml == null ? null : com.tscript.intellij.tdk.TscriptLibraryRoots.projectPackages(toml);
            if (packages != null) {
                for (PsiElement module : modules) {
                    var file = module.getContainingFile() == null ? null : module.getContainingFile().getVirtualFile();
                    if (file != null && com.intellij.openapi.vfs.VfsUtilCore.isAncestor(packages, file, true)) return module;
                }
            }
            return modules.get(0);
        }

        /** Renaming the package's module does not rename the dependency: its name is the package's. */
        @Override
        public PsiElement handleElementRename(@NotNull String newElementName) {
            return myElement;
        }
    }

    static final class ModuleReference extends PsiReferenceBase<PsiElement> {

        ModuleReference(@NotNull PsiElement element, @NotNull TextRange range) {
            super(element, range, true);
        }

        @Override
        public @Nullable PsiElement resolve() {
            String module = getValue();
            return module.isEmpty() ? null : TscriptModuleIndex.findModule(myElement.getProject(), module);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return TscriptModuleIndex.getAllModuleNames(myElement.getProject()).stream()
                    .map(name -> {
                        PsiElement module = TscriptModuleIndex.findModule(myElement.getProject(), name);
                        return LookupElementBuilder.create(name)
                                .withIcon(TscriptIcons.moduleIcon(module == null ? null : module.getContainingFile()));
                    })
                    .toArray();
        }

        /** A module in a package ({@code a.b}) keeps its package when only its last name changes. */
        @Override
        public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
            String old = getValue();
            // a module is renamed with its file
            String name = com.tscript.intellij.psi.TscriptFile.withoutExtension(newElementName);
            if (old.contains(".") && !name.contains(".")) {
                name = old.substring(0, old.lastIndexOf('.') + 1) + name;
            }
            return super.handleElementRename(name);
        }
    }
}
