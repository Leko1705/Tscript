package com.tscript.intellij.run;

import com.intellij.execution.filters.Filter;
import com.intellij.execution.filters.OpenFileHyperlinkInfo;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.index.TscriptModuleIndex;
import com.tscript.intellij.psi.TscriptModuleDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Links stack trace lines of the Tscript runtime to the source:
 * {@code in foo (line: 3; module: utils)} and {@code near line 3 in module: utils}.
 */
public class TscriptConsoleFilter implements Filter {

    private static final Pattern FRAME = Pattern.compile("\\(line: (\\d+); module: ([\\w.]+)\\)");
    private static final Pattern INTERNAL = Pattern.compile("near line (\\d+) in module: ([\\w.]+)");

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
            items.add(new ResultItem(lineStart + matcher.start(), lineStart + matcher.end(),
                    new OpenFileHyperlinkInfo(project, file, Math.max(0, lineNumber - 1))));
        }
    }

    private @Nullable VirtualFile findModuleFile(String module) {
        if (project.isDisposed() || DumbService.isDumb(project)) return null;
        return ReadAction.compute(() -> {
            TscriptModuleDeclaration declaration = TscriptModuleIndex.findModule(project, module);
            return declaration == null ? null : declaration.getContainingFile().getVirtualFile();
        });
    }
}
