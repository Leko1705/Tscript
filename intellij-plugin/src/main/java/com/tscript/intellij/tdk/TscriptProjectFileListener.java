package com.tscript.intellij.tdk;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.tscript.intellij.project.TsrtFileType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Updates "External Libraries" when a project file ({@code .tsrt}) changes: it may add or remove its own tdk. */
public class TscriptProjectFileListener implements BulkFileListener {

    private final Project project;

    public TscriptProjectFileListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void after(@NotNull List<? extends @NotNull VFileEvent> events) {
        if (project.isDisposed()) return;
        for (VFileEvent event : events) {
            String path = event.getPath();
            if (path.endsWith("." + TsrtFileType.INSTANCE.getDefaultExtension())) {
                VirtualFile file = event.getFile();
                if (file == null || file.isValid() || event instanceof com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent) {
                    TscriptTdkStartupActivity.fireChanged(project);
                    return;
                }
            }
        }
    }
}
