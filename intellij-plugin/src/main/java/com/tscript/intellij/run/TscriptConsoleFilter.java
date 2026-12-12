package com.tscript.intellij.run;

import com.intellij.execution.filters.Filter;
import com.intellij.execution.filters.OpenFileHyperlinkInfo;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.intellij.psi.PsiElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Links stack trace lines of the Tscript runtime to the source:
 * {@code in foo (line: 3; module: utils)} and {@code near line 3 in module: utils}, with
 * {@code file: <path>} for code of an included file. Like the library frames of Java stack traces,
 * the links to files outside the project's content (e.g. modules of the tdk or of {@code TSCRIPT_PATH})
 * are grayed.
 */
public class TscriptConsoleFilter implements Filter {

    private static final Pattern FRAME = Pattern.compile("\\(line: (\\d+); module: ([\\w.]+)\\)");
    private static final Pattern INTERNAL = Pattern.compile("near line (\\d+) in module: ([\\w.]++)(?! \\(file: )");
    /** Code of an included file: {@code (line: 3; module: main; file: /path/lib.tscript)}. */
    private static final Pattern INCLUDED_FRAME = Pattern.compile("\\(line: (\\d+); module: [\\w.]+; file: ([^)]+)\\)");
    private static final Pattern INCLUDED_INTERNAL = Pattern.compile("near line (\\d+) in module: [\\w.]+ \\(file: ([^)]+)\\)");
    /** {@code in /path/to/main.tscript (line: 3)}, printed for compile errors. */
    private static final Pattern COMPILE_ERROR = Pattern.compile("in (.+\\.tscript) \\(line: (\\d+)\\)");

    private final Project project;

    public TscriptConsoleFilter(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public @Nullable Result applyFilter(@NotNull String line, int entireLength) {
        int lineStart = entireLength - line.length();
        List<ResultItem> items = new ArrayList<>();
        collect(FRAME.matcher(line), lineStart, items);
        collect(INTERNAL.matcher(line), lineStart, items);
        collectIncluded(INCLUDED_FRAME.matcher(line), lineStart, items);
        collectIncluded(INCLUDED_INTERNAL.matcher(line), lineStart, items);
        collectFiles(COMPILE_ERROR.matcher(line), lineStart, items);
        return items.isEmpty() ? null : new Result(items);
    }

    private void collect(Matcher matcher, int lineStart, List<ResultItem> items) {
        while (matcher.find()) {
            int lineNumber;
            try {
                lineNumber = Integer.parseInt(matcher.group(1));
            }
            catch (NumberFormatException e) {
                continue;
            }
            String module = matcher.group(2);
            VirtualFile file = findModuleFile(module);
            if (file == null) continue;
            items.add(link(lineStart + matcher.start(), lineStart + matcher.end(), file, lineNumber));
        }
    }

    /** Links a line of an included file (group 1: line, group 2: path). */
    private void collectIncluded(Matcher matcher, int lineStart, List<ResultItem> items) {
        while (matcher.find()) {
            int lineNumber;
            try {
                lineNumber = Integer.parseInt(matcher.group(1));
            }
            catch (NumberFormatException e) {
                continue;
            }
            VirtualFile file = LocalFileSystem.getInstance().findFileByPath(matcher.group(2));
            if (file == null) continue;
            items.add(link(lineStart + matcher.start(), lineStart + matcher.end(), file, lineNumber));
        }
    }

    private void collectFiles(Matcher matcher, int lineStart, List<ResultItem> items) {
        while (matcher.find()) {
            int lineNumber;
            try {
                lineNumber = Integer.parseInt(matcher.group(2));
            }
            catch (NumberFormatException e) {
                continue;
            }
            VirtualFile file = LocalFileSystem.getInstance().findFileByPath(matcher.group(1));
            if (file == null) continue;
            items.add(link(lineStart + matcher.start(1), lineStart + matcher.end(), file, lineNumber));
        }
    }

    /** A link to a line of a file, grayed if the file is not part of the project. */
    private ResultItem link(int start, int end, VirtualFile file, int lineNumber) {
        return new ResultItem(start, end, new OpenFileHyperlinkInfo(project, file, Math.max(0, lineNumber - 1)),
                !isInProject(file));
    }

    /** Whether a file is in the content of the project (not e.g. in a library root). */
    private boolean isInProject(VirtualFile file) {
        if (project.isDisposed()) return false;
        return ReadAction.compute(() -> ProjectFileIndex.getInstance(project).isInContent(file));
    }

    private @Nullable VirtualFile findModuleFile(String module) {
        if (project.isDisposed() || DumbService.isDumb(project)) return null;
        return ReadAction.compute(() -> {
            PsiElement declaration = TscriptModuleIndex.findModule(project, module);
            return declaration == null ? null : declaration.getContainingFile().getVirtualFile();
        });
    }
}
