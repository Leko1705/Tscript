package com.tscript.intellij.tdk;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.util.indexing.FileBasedIndex;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.project.TscriptModuleLocations;
import com.tscript.intellij.project.TscriptProjectFiles;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Updates "External Libraries" when a project file ({@code tscript.toml}) changes: it may add or remove its own tdk.
 * If its source directories changed, the modules of its files are named anew (they are named after their path in them).
 * When the packages of a project ({@code <project>/.tscript/packages}) appear or disappear, e.g. because
 * {@code tscript install} ran in a terminal, the IDE indexes them (or forgets them) without a restart.
 */
public class TscriptProjectFileListener implements BulkFileListener {

    private final Project project;

    public TscriptProjectFileListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void after(@NotNull List<? extends @NotNull VFileEvent> events) {
        if (project.isDisposed()) return;
        boolean changed = false, packages = false;
        for (VFileEvent event : events) {
            String path = event.getPath();
            if (isPackagesPath(event)) packages = true;
            if (!TscriptProjectFiles.isProjectFilePath(path)) continue;
            VirtualFile file = event.getFile();
            boolean deleted = event instanceof com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent;
            if (TscriptModuleLocations.refresh(path, deleted ? null : file)) reindexModules(path);
            if (file == null || file.isValid() || deleted) changed = true;
        }
        if (changed) TscriptTdkStartupActivity.fireChanged(project);
        if (changed || packages) TscriptTdkStartupActivity.firePackagesChanged(project);
    }

    /**
     * Whether the event adds, removes or moves the folder of the packages of a project or the folder
     * {@code .tscript} that holds it (the files in it are watched as a library once it is one).
     */
    private static boolean isPackagesPath(@NotNull VFileEvent event) {
        if (!(event instanceof com.intellij.openapi.vfs.newvfs.events.VFileCreateEvent
                || event instanceof com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
                || event instanceof com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
                || event instanceof com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent
                || event instanceof com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent)) return false;
        String path = event.getPath().replace('\\', '/');
        if (event instanceof com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent move) {
            return isPackagesPath(path) || isPackagesPath(move.getOldPath().replace('\\', '/'));
        }
        if (event instanceof com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent property) {
            return VirtualFile.PROP_NAME.equals(property.getPropertyName())
                    && (isPackagesPath(path) || isPackagesPath(property.getOldPath().replace('\\', '/')));
        }
        return isPackagesPath(path);
    }

    private static boolean isPackagesPath(@NotNull String path) {
        String folder = "/" + TscriptLibraries.PROJECT_FOLDER;
        return path.endsWith(folder) || path.endsWith(folder + "/" + TscriptLibraries.PACKAGES_FOLDER);
    }

    /** Indexes the Tscript files of the project of a project file again: their module names may have changed. */
    private void reindexModules(@NotNull String tomlPath) {
        int slash = Math.max(tomlPath.lastIndexOf('/'), tomlPath.lastIndexOf('\\'));
        VirtualFile directory = slash < 0 ? null : LocalFileSystem.getInstance().findFileByPath(tomlPath.substring(0, slash));
        if (directory == null || !directory.isValid()) return;
        VfsUtilCore.iterateChildrenRecursively(directory, null, child -> {
            if (!child.isDirectory() && TscriptFileType.INSTANCE.getDefaultExtension().equals(child.getExtension())) {
                FileBasedIndex.getInstance().requestReindex(child);
            }
            return true;
        });
        DaemonCodeAnalyzer.getInstance(project).restart();
    }
}
