package com.tscript.intellij.project;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.impl.DirectoryIndexExcludePolicy;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.tdk.TscriptTdkLibraryProvider;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Excludes {@code <project>/.tscript} (the packages installed by {@code tscript install}) from the
 * project's own files, as PyCharm excludes a {@code .venv}: they are no sources of the project (not
 * searched, not inspected) but a library (see {@link TscriptTdkLibraryProvider}).
 */
public class TscriptPackagesExcludePolicy implements DirectoryIndexExcludePolicy {

    private final Project project;

    public TscriptPackagesExcludePolicy(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public String @NotNull [] getExcludeUrlsForProject() {
        List<String> result = new ArrayList<>();
        for (VirtualFile projectFile : TscriptTdkLibraryProvider.projectFiles(project)) {
            VirtualFile dir = projectFile.getParent();
            if (dir != null) result.add(dir.getUrl() + "/" + TscriptLibraries.PROJECT_FOLDER);
        }
        return result.toArray(String[]::new);
    }
}
