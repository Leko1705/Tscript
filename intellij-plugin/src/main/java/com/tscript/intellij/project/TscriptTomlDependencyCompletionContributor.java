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
import com.tscript.pkg.PackageRegistry;
import com.tscript.pkg.VersionReq;
import com.intellij.openapi.vfs.VirtualFile;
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
 * {@code tscript.toml}: the packages and modules of the library roots of the project
 * ({@code TSCRIPT_HOME/lib}, the project's {@code .tscript/packages}, {@code TSCRIPT_HOME/packages},
 * {@code TSCRIPT_PATH}), of the bundled tdk and of the registry (its list of names, loaded in the
 * background, see {@link TscriptRegistryCache}). A completed name gets its version as a requirement:
 * {@code colors = "1.2"} (compatible updates) for the newest version of the registry, {@code "1.2.0"} if installed,
 * {@code "*"} if it has none. Versions complete with the versions of the registry, too.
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
                if (addVersions(parameters, result)) return;
                TomlTable table = dependencyTable(position);
                if (table == null) return;
                Set<String> declared = new HashSet<>();
                TomlKeyValue current = PsiTreeUtil.getParentOfType(position, TomlKeyValue.class);
                for (TomlKeyValue entry : table.getEntries()) {
                    if (entry != current && entry.getKey() != null) declared.add(entry.getKey().getText());
                }
                var file = parameters.getOriginalFile().getVirtualFile();
                for (Candidate candidate : candidates(file).values()) {
                    if (declared.contains(candidate.name())) continue;
                    result.addElement(LookupElementBuilder.create(candidate.name())
                            .withIcon(TscriptIcons.PACKAGE)
                            .withTailText(candidate.version() == null ? null : " " + candidate.version(), true)
                            .withTypeText(candidate.location(), true)
                            .withInsertHandler((insertion, item) -> insertVersion(insertion, candidate)));
                }
            }
        });
    }

    /**
     * Completes the version of a dependency in its string: {@code regex = "<caret>"},
     * {@code regex = { version = "<caret>" }} and {@code version} of {@code [dependencies.regex]}:
     * the installed version and {@code "*"} (any).
     * @return whether the position is a version
     */
    private static boolean addVersions(@NotNull CompletionParameters parameters, @NotNull CompletionResultSet result) {
        PsiElement literal = PsiTreeUtil.getParentOfType(parameters.getPosition(), org.toml.lang.psi.TomlLiteral.class, false);
        if (literal == null) return false;
        String dependency = dependencyOfVersion(literal);
        if (dependency == null) return false;
        String text = literal.getText();
        if (text.isEmpty() || (text.charAt(0) != '"' && text.charAt(0) != '\'') || text.startsWith("\"\"\"") || text.startsWith("'''")) return true;
        int start = literal.getTextRange().getStartOffset() + 1;
        int caret = parameters.getOffset();
        if (caret < start) return true;
        String prefix = parameters.getPosition().getContainingFile().getText().substring(start, caret);
        CompletionResultSet versions = result.withPrefixMatcher(prefix);
        Candidate candidate = candidates(parameters.getOriginalFile().getVirtualFile()).get(dependency);
        if (candidate != null && candidate.version() != null && !candidate.location().equals(REGISTRY)) {
            versions.addElement(com.intellij.codeInsight.completion.PrioritizedLookupElement.withPriority(
                    LookupElementBuilder.create(candidate.version()).withTypeText("installed", true), 3));
        }
        if (TscriptLibraries.isIdentifier(dependency) && TscriptRegistryCache.state(dependency) == TscriptRegistryCache.State.KNOWN) {
            PackageRegistry.Entry entry = TscriptRegistryCache.entry(dependency);
            if (entry != null) {
                int order = 0;
                Set<String> added = new HashSet<>();
                for (PackageRegistry.Release release : entry.versions().values()) { // newest first
                    if (release.yanked()) continue;
                    String requirement = VersionReq.caretOf(release.version());
                    if (!added.add(requirement)) continue;
                    double priority = 2 - order++ * 0.001; // keeps the order of the registry: newest first
                    versions.addElement(com.intellij.codeInsight.completion.PrioritizedLookupElement.withPriority(
                            LookupElementBuilder.create(requirement).withTypeText(REGISTRY, true), priority));
                }
            }
        }
        versions.addElement(com.intellij.codeInsight.completion.PrioritizedLookupElement.withPriority(
                LookupElementBuilder.create(ANY_VERSION).withTypeText("any version", true), 1));
        result.stopHere();
        return true;
    }

    /** The name of the dependency whose version the literal is in a {@code tscript.toml}, or null. */
    static @Nullable String dependencyOfVersion(@NotNull PsiElement literal) {
        var file = literal.getContainingFile();
        if (file == null || !TscriptProjectFiles.FILE_NAME.equals(file.getOriginalFile().getName())) return null;
        if (!(literal.getParent() instanceof TomlKeyValue keyValue) || keyValue.getKey() == null) return null;
        String key = keyValue.getKey().getText();
        PsiElement owner = keyValue.getParent();
        if (owner instanceof TomlTable table) {
            String header = header(table);
            if ("dependencies".equals(header)) return key;                                       // regex = "1.2"
            if (header != null && header.startsWith("dependencies.") && key.equals("version")) {  // [dependencies.regex]
                return header.substring("dependencies.".length());
            }
            return null;
        }
        if (owner instanceof org.toml.lang.psi.TomlInlineTable inline && key.equals("version")   // regex = { version = "1.2" }
                && inline.getParent() instanceof TomlKeyValue dependency && dependency.getKey() != null
                && dependency.getParent() instanceof TomlTable table && "dependencies".equals(header(table))) {
            return dependency.getKey().getText();
        }
        return null;
    }

    private static @Nullable String header(@NotNull TomlTable table) {
        return table.getHeader() == null || table.getHeader().getKey() == null ? null : table.getHeader().getKey().getText();
    }

    /** A package that can be a dependency. */
    public record Candidate(String name, @Nullable String version, String location) {
    }

    /** the location of the packages of the registry */
    public static final String REGISTRY = "registry";

    /** The packages that can be dependencies of any project, by name (without the registry). */
    public static @NotNull Map<String, Candidate> candidates() {
        return candidates(null, false);
    }

    /** The packages that can be dependencies of the project of the file, by name (with the registry). */
    public static @NotNull Map<String, Candidate> candidates(@Nullable VirtualFile context) {
        return candidates(context, true);
    }

    private static @NotNull Map<String, Candidate> candidates(@Nullable VirtualFile context, boolean registry) {
        Map<String, Candidate> result = new LinkedHashMap<>();
        TscriptLibraries libraries = TscriptLibraryRoots.libraries(context);
        for (TscriptLibraries.AvailablePackage available : libraries.availablePackages().values()) {
            String location = available.root().getFileName() == null ? available.root().toString() : available.root().getFileName().toString();
            result.put(available.name(), new Candidate(available.name(), available.version(), location));
        }
        // the bundled tdk, unless the library roots replace it
        if (!TscriptLibraryRoots.providesTdk()) {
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
        if (registry) {
            for (Map.Entry<String, String> e : TscriptRegistryCache.names().entrySet()) {
                result.putIfAbsent(e.getKey(), new Candidate(e.getKey(), e.getValue(), REGISTRY));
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

    private static String caretOf(String version) {
        try {
            return VersionReq.caretOf(com.tscript.pkg.Version.parse(version));
        }
        catch (IllegalArgumentException e) {
            return version;
        }
    }

    /** Adds {@code = "<version>"} after the name unless the line has a value already. */
    private static void insertVersion(@NotNull InsertionContext context, @NotNull Candidate candidate) {
        Document document = context.getDocument();
        int offset = context.getTailOffset();
        int lineEnd = document.getLineEndOffset(document.getLineNumber(offset));
        if (document.getText().substring(offset, lineEnd).contains("=")) return;
        String version = candidate.version() == null ? ANY_VERSION
                : candidate.location().equals(REGISTRY) ? caretOf(candidate.version()) : candidate.version();
        String value = " = \"" + version + "\"";
        document.insertString(offset, value);
        context.getEditor().getCaretModel().moveToOffset(offset + value.length());
    }
}
