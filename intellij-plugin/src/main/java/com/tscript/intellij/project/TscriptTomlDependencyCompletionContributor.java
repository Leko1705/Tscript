package com.tscript.intellij.project;

import com.intellij.codeInsight.completion.CompletionContributor;
import com.intellij.codeInsight.completion.CompletionParameters;
import com.intellij.codeInsight.completion.CompletionProvider;
import com.intellij.codeInsight.completion.CompletionResultSet;
import com.intellij.codeInsight.completion.CompletionType;
import com.intellij.codeInsight.completion.InsertionContext;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.openapi.editor.Document;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.ProcessingContext;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.intellij.tdk.TscriptTdk;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.toml.lang.psi.TomlKeySegment;
import org.toml.lang.psi.TomlKeyValue;
import org.toml.lang.psi.TomlTable;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Completes the names of the packages that can be dependencies in [dependencies] of a
 * {@code tscript.toml}: the packages and modules of the library roots ({@code TSCRIPT_HOME/lib},
 * {@code TSCRIPT_HOME/packages}, {@code TSCRIPT_PATH}) and of the bundled tdk. A completed name
 * gets its installed version: {@code regex = "1.2.0"} ({@code "*"} if it has none).
 */
public class TscriptTomlDependencyCompletionContributor extends CompletionContributor {

    /** the version of a dependency without a known version */
    public static final String ANY_VERSION = "*";

    public TscriptTomlDependencyCompletionContributor() {
        extend(CompletionType.BASIC, PlatformPatterns.psiElement(), new CompletionProvider<>() {
            @Override
            protected void addCompletions(@NotNull CompletionParameters parameters, @NotNull ProcessingContext context,
                                          @NotNull CompletionResultSet result) {
                PsiElement position = parameters.getPosition();
                TomlTable table = dependencyTable(position);
                if (table == null) return;
                Set<String> declared = new HashSet<>();
                TomlKeyValue current = PsiTreeUtil.getParentOfType(position, TomlKeyValue.class);
                for (TomlKeyValue entry : table.getEntries()) {
                    if (entry != current && entry.getKey() != null) declared.add(entry.getKey().getText());
                }
                for (Candidate candidate : candidates().values()) {
                    if (declared.contains(candidate.name())) continue;
                    result.addElement(LookupElementBuilder.create(candidate.name())
                            .withIcon(TscriptIcons.MODULE)
                            .withTailText(candidate.version() == null ? null : " " + candidate.version(), true)
                            .withTypeText(candidate.location(), true)
                            .withInsertHandler((insertion, item) -> insertVersion(insertion, candidate)));
                }
            }
        });
    }

    /** A package that can be a dependency. */
    public record Candidate(String name, @Nullable String version, String location) {
    }

    /** The packages that can be dependencies, by name. */
    public static @NotNull Map<String, Candidate> candidates() {
        Map<String, Candidate> result = new LinkedHashMap<>();
        TscriptLibraries libraries = TscriptLibraryRoots.libraries();
        for (TscriptLibraries.AvailablePackage available : libraries.availablePackages().values()) {
            String location = available.root().getFileName() == null ? available.root().toString() : available.root().getFileName().toString();
            result.put(available.name(), new Candidate(available.name(), available.version(), location));
        }
        // the bundled tdk, unless the library roots replace it
        if (!TscriptLibraryRoots.providesStd()) {
            try (Stream<Path> files = Files.list(TscriptTdk.getDirectory())) {
                files.map(file -> file.getFileName().toString())
                        .filter(name -> name.endsWith(TscriptLibraries.EXTENSION))
                        .map(name -> name.substring(0, name.length() - TscriptLibraries.EXTENSION.length()))
                        .filter(TscriptLibraries::isIdentifier)
                        .sorted()
                        .forEach(name -> result.putIfAbsent(name, new Candidate(name, null, "builtin")));
            }
            catch (java.io.IOException | UncheckedIOException ignored) {
            }
        }
        return result;
    }

    /** The [dependencies] table, if the position is a key of it in a {@code tscript.toml}. */
    static @Nullable TomlTable dependencyTable(@NotNull PsiElement position) {
        if (!(position.getParent() instanceof TomlKeySegment segment)) return null;
        var file = position.getContainingFile();
        if (file == null || !TscriptProjectFiles.FILE_NAME.equals(file.getOriginalFile().getName())) return null;
        TomlKeyValue keyValue = PsiTreeUtil.getParentOfType(segment, TomlKeyValue.class);
        if (keyValue == null || keyValue.getKey() == null || keyValue.getKey().getSegments().indexOf(segment) != 0) return null;
        if (!(keyValue.getParent() instanceof TomlTable table) || table.getHeader() == null || table.getHeader().getKey() == null
                || !"dependencies".equals(table.getHeader().getKey().getText())) return null;
        return table;
    }

    /** Adds {@code = "<version>"} after the name unless the line has a value already. */
    private static void insertVersion(@NotNull InsertionContext context, @NotNull Candidate candidate) {
        Document document = context.getDocument();
        int offset = context.getTailOffset();
        int lineEnd = document.getLineEndOffset(document.getLineNumber(offset));
        if (document.getText().substring(offset, lineEnd).contains("=")) return;
        String value = " = \"" + (candidate.version() != null ? candidate.version() : ANY_VERSION) + "\"";
        document.insertString(offset, value);
        context.getEditor().getCaretModel().moveToOffset(offset + value.length());
    }
}
