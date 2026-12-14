package com.tscript.intellij.project;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.ExternalAnnotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.tscript.library.LibraryException;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.PackageRegistry;
import com.tscript.pkg.VersionReq;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlPosition;
import org.tomlj.TomlTable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Checks a {@code tscript.toml} as the runtime reads it (see {@link ProjectFile#check}): unknown
 * keys, wrong types, source directories and dependencies that do not exist, dependencies that
 * are not installed (a warning with a quick fix that installs them: {@code tscript run} would
 * install them, too). Errors in a dependency's project file are shown on the first line.
 * <p>
 * Dependencies of the registry are checked against it, as far as it is known (see
 * {@link TscriptRegistryCache}; nothing is reported without network): a package that the registry
 * does not have (and no library root either), a version requirement that no version matches, and
 * newer versions that the requirement leaves out.
 */
public class TscriptTomlAnnotator extends ExternalAnnotator<TscriptTomlAnnotator.Input, List<TscriptTomlAnnotator.Problem>> {

    public record Input(Path file, String text) {
    }

    /**
     * @param line the line (from 1), or -1 for the first line
     * @param installable whether {@code tscript install} solves it (a dependency that is not installed)
     */
    public record Problem(int line, String message, boolean error, boolean installable) {
        public Problem(int line, String message, boolean error) {
            this(line, message, error, false);
        }
    }

    @Override
    public @Nullable Input collectInformation(@NotNull PsiFile file) {
        if (!TscriptProjectFiles.isToml(file.getVirtualFile())) return null;
        try {
            return new Input(file.getVirtualFile().toNioPath(), file.getText());
        }
        catch (UnsupportedOperationException e) {
            return null;
        }
    }

    @Override
    public @Nullable List<Problem> doAnnotate(Input input) {
        if (input == null) return null;
        List<Problem> problems = check(input.file(), input.text());
        problems.addAll(registryProblems(input.file(), input.text(), problems));
        return problems;
    }

    /** The problems of a project file with the given text. */
    public static @NotNull List<Problem> check(@NotNull Path file, @NotNull String text) {
        List<Problem> problems = new ArrayList<>();
        try {
            ProjectFile project = ProjectFile.check(file, text);
            for (String warning : project.getWarnings()) problems.add(new Problem(-1, warning, false));
        }
        catch (InvalidProjectFileException e) {
            boolean here = e.getFile() == null || e.getFile().equals(file.toAbsolutePath().normalize());
            String message = here ? e.getDescription() : e.getMessage();
            problems.add(new Problem(here ? e.getLine() : -1, message, true, message.contains("(run 'tscript install')")));
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (RuntimeException e) {
            problems.add(new Problem(-1, String.valueOf(e.getMessage()), true));
        }
        return problems;
    }

    /**
     * The problems of the dependencies of the registry, as far as the registry is known.
     * @param found the problems found already: a dependency that is not installed is not reported
     *              twice if the registry does not have it either
     */
    public static @NotNull List<Problem> registryProblems(@NotNull Path file, @NotNull String text, @NotNull List<Problem> found) {
        List<Problem> problems = new ArrayList<>();
        TomlParseResult toml = Toml.parse(text);
        if (toml.hasErrors() || !(toml.get(List.of("dependencies")) instanceof TomlTable dependencies)) return problems;
        TscriptLibraries libraries = TscriptLibraries.forProject(file.toAbsolutePath().normalize().getParent());
        for (String name : dependencies.keySet()) {
            Object value = dependencies.get(List.of(name));
            String requirement;
            if (value instanceof String s) requirement = s;
            else if (value instanceof TomlTable table && !table.contains("path") && !table.contains("git") && !table.contains("url")) {
                requirement = table.getString("version");
            }
            else continue; // a path, git or a url: no package of the registry
            TomlPosition position = toml.inputPositionOf(List.of("dependencies", name));
            int line = position != null ? position.line() : -1;
            TscriptLibraries.LibraryModule local;
            try {
                local = libraries.findModule(name);
            }
            catch (LibraryException e) {
                continue;
            }
            if (local != null && TscriptLibraries.installedVersion(local.root(), name) == null) continue; // builtin or copied by hand
            switch (TscriptRegistryCache.state(name)) {
                case MISSING -> {
                    if (local != null) continue;
                    found.removeIf(p -> p.line() == line && p.installable());
                    String registry = TscriptRegistryCache.url().equals(PackageRegistry.DEFAULT_URL) ? "the registry" : "the registry " + TscriptRegistryCache.url();
                    problems.add(new Problem(line, "there is no package '" + name + "' in " + registry, true));
                }
                case KNOWN -> {
                    PackageRegistry.Entry entry = TscriptRegistryCache.entry(name);
                    VersionReq req;
                    try {
                        req = requirement == null ? VersionReq.ANY : VersionReq.parse(requirement);
                    }
                    catch (IllegalArgumentException e) {
                        continue; // reported by the check of the project file
                    }
                    if (entry == null) continue;
                    PackageRegistry.Release newest = null, newestMatching = null;
                    for (PackageRegistry.Release release : entry.versions().values()) { // newest first
                        if (release.yanked()) continue;
                        if (newest == null) newest = release;
                        if (newestMatching == null && req.matches(release.version())) newestMatching = release;
                    }
                    if (newestMatching == null) {
                        StringJoiner available = new StringJoiner(", ");
                        for (PackageRegistry.Release r : entry.versions().descendingMap().values()) if (!r.yanked()) available.add(r.version().toString());
                        problems.add(new Problem(line, "no version of '" + name + "' matches \"" + requirement + "\"; the registry has "
                                + (available.length() == 0 ? "none" : available), true));
                    }
                    else if (newest != null && newest.version().compareTo(newestMatching.version()) > 0) {
                        problems.add(new Problem(line, name + " " + newest.version() + " is available (\"" + requirement + "\" stays below it: \""
                                + VersionReq.caretOf(newest.version()) + "\" for it)", false));
                    }
                }
                case UNKNOWN -> {
                    // not loaded yet or no network: nothing to report
                }
            }
        }
        return problems;
    }

    @Override
    public void apply(@NotNull PsiFile file, List<Problem> problems, @NotNull AnnotationHolder holder) {
        if (problems == null || problems.isEmpty()) return;
        Document document = PsiDocumentManager.getInstance(file.getProject()).getDocument(file);
        if (document == null) return;
        for (Problem problem : problems) {
            int line = Math.max(0, Math.min(problem.line() > 0 ? problem.line() - 1 : 0, document.getLineCount() - 1));
            TextRange range = document.getLineCount() == 0 ? TextRange.EMPTY_RANGE
                    : new TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line));
            HighlightSeverity severity = problem.installable() ? HighlightSeverity.WARNING
                    : problem.error() ? HighlightSeverity.ERROR : HighlightSeverity.WEAK_WARNING;
            var builder = holder.newAnnotation(severity, problem.message()).range(range);
            if (problem.installable() && file.getVirtualFile() != null && file.getVirtualFile().isInLocalFileSystem()) {
                builder = builder.withFix(new TscriptInstallPackagesFix(file.getVirtualFile().toNioPath()));
            }
            builder.create();
        }
    }
}
