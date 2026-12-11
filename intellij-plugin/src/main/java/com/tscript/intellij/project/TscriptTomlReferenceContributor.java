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
import org.toml.lang.psi.TomlKeyValue;
import org.toml.lang.psi.TomlLiteral;
import org.toml.lang.psi.TomlTable;

/**
 * {@code main} of [run] in a {@code tscript.toml} refers to the module it runs: navigation,
 * completion, and renaming the module updates it.
 */
public class TscriptTomlReferenceContributor extends PsiReferenceContributor {

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        registrar.registerReferenceProvider(PlatformPatterns.psiElement(TomlLiteral.class), new PsiReferenceProvider() {
            @Override
            public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element, @NotNull ProcessingContext context) {
                TextRange range = isMainModule(element) ? valueRange(element.getText()) : null;
                return range == null ? PsiReference.EMPTY_ARRAY : new PsiReference[]{new ModuleReference(element, range)};
            }
        });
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

    /** The text in the quotes of a one-line string ("main" or 'main'), or null. */
    private static @Nullable TextRange valueRange(@NotNull String text) {
        if (text.length() < 2 || text.startsWith("\"\"\"") || text.startsWith("'''")) return null;
        char quote = text.charAt(0);
        if ((quote != '"' && quote != '\'') || text.charAt(text.length() - 1) != quote) return null;
        return new TextRange(1, text.length() - 1);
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
                    .map(name -> LookupElementBuilder.create(name).withIcon(TscriptIcons.MODULE))
                    .toArray();
        }

        /** A module in a package ({@code a.b}) keeps its package when only its last name changes. */
        @Override
        public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
            String old = getValue();
            String name = newElementName;
            if (old.contains(".") && !newElementName.contains(".")) {
                name = old.substring(0, old.lastIndexOf('.') + 1) + newElementName;
            }
            return super.handleElementRename(name);
        }
    }
}
