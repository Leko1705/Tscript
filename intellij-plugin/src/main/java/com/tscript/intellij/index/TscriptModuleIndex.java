package com.tscript.intellij.index;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.indexing.*;
import com.intellij.util.io.EnumeratorStringDescriptor;
import com.intellij.util.io.KeyDescriptor;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptModuleDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Maps module names (declared with {@code module <name>;}) to the files declaring them. */
public class TscriptModuleIndex extends ScalarIndexExtension<String> {

    public static final ID<String, Void> NAME = ID.create("tscript.module.names");

    @Override
    public @NotNull ID<String, Void> getName() {
        return NAME;
    }

    @Override
    public @NotNull DataIndexer<String, Void, FileContent> getIndexer() {
        return content -> {
            String module = readModuleName(content.getContentAsText());
            return module == null ? Collections.emptyMap() : Collections.singletonMap(module, null);
        };
    }

    /** Reads the module name from the beginning of a Tscript source text. */
    public static @Nullable String readModuleName(@NotNull CharSequence text) {
        TscriptLexer lexer = new TscriptLexer();
        lexer.start(text);
        skipIgnored(lexer);
        if (lexer.getTokenType() != TscriptTokenTypes.MODULE) return null;
        lexer.advance();
        skipIgnored(lexer);
        StringBuilder name = new StringBuilder();
        while (lexer.getTokenType() == TscriptTokenTypes.IDENTIFIER) {
            name.append(lexer.getTokenText());
            lexer.advance();
            skipIgnored(lexer);
            if (lexer.getTokenType() != TscriptTokenTypes.DOT) break;
            name.append('.');
            lexer.advance();
            skipIgnored(lexer);
        }
        if (name.isEmpty() || name.charAt(name.length() - 1) == '.') return null;
        return name.toString();
    }

    private static void skipIgnored(TscriptLexer lexer) {
        while (lexer.getTokenType() == TscriptTokenTypes.WHITE_SPACE || TscriptTokenTypes.COMMENTS.contains(lexer.getTokenType())) {
            lexer.advance();
        }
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

    // ---------------------------------------------------------------------------- queries

    public static @NotNull List<TscriptModuleDeclaration> findModules(@NotNull Project project, @NotNull String name) {
        if (DumbService.isDumb(project)) return List.of();
        Collection<VirtualFile> files = FileBasedIndex.getInstance().getContainingFiles(NAME, name, GlobalSearchScope.allScope(project));
        List<TscriptModuleDeclaration> result = new ArrayList<>();
        PsiManager manager = PsiManager.getInstance(project);
        for (VirtualFile file : files) {
            PsiFile psi = manager.findFile(file);
            if (psi instanceof TscriptFile tscriptFile) {
                TscriptModuleDeclaration module = tscriptFile.getModuleDeclaration();
                if (module != null && name.equals(module.getName())) result.add(module);
            }
        }
        result.sort(Comparator.comparing(m -> m.getContainingFile().getVirtualFile().getPath()));
        return result;
    }

    public static @Nullable TscriptModuleDeclaration findModule(@NotNull Project project, @NotNull String name) {
        List<TscriptModuleDeclaration> modules = findModules(project, name);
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
