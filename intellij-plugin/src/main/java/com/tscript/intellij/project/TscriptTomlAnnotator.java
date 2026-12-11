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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks a {@code tscript.toml} as the runtime reads it (see {@link ProjectFile#check}): unknown
 * keys, wrong types, source directories and dependencies that do not exist, dependencies that
 * are not installed. Errors in a dependency's project file are shown on the first line.
 */
public class TscriptTomlAnnotator extends ExternalAnnotator<TscriptTomlAnnotator.Input, List<TscriptTomlAnnotator.Problem>> {

    public record Input(Path file, String text) {
    }

    /** @param line the line (from 1), or -1 for the first line */
    public record Problem(int line, String message, boolean error) {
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
        return input == null ? null : check(input.file(), input.text());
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
            problems.add(new Problem(here ? e.getLine() : -1, here ? e.getDescription() : e.getMessage(), true));
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (RuntimeException e) {
            problems.add(new Problem(-1, String.valueOf(e.getMessage()), true));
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
            holder.newAnnotation(problem.error() ? HighlightSeverity.ERROR : HighlightSeverity.WEAK_WARNING, problem.message())
                    .range(range)
                    .create();
        }
    }
}
