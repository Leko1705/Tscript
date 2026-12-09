package com.tscript.intellij.tdk;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.AdditionalLibraryRootsListener;
import com.intellij.openapi.startup.StartupActivity;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import java.io.UncheckedIOException;
import java.util.List;

/**
 * Extracts the bundled Tscript Development Kit when a project opens and makes it known to the
 * VFS, so that {@link TscriptTdkLibraryProvider} can show it.
 */
public class TscriptTdkStartupActivity implements StartupActivity.DumbAware {

    private static final Logger LOG = Logger.getInstance(TscriptTdkStartupActivity.class);

    @Override
    public void runActivity(@NotNull Project project) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            VirtualFile root;
            try {
                root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(TscriptTdk.getDirectory());
            }
            catch (UncheckedIOException e) {
                LOG.warn(e);
                return;
            }
            if (root == null || project.isDisposed()) return;
            root.refresh(false, true);
            fireChanged(project);
        });
    }

    /** Tells the IDE to ask {@link TscriptTdkLibraryProvider} again. */
    static void fireChanged(@NotNull Project project) {
        VirtualFile root = TscriptTdkLibraryProvider.bundledRoot();
        if (root == null) return;
        boolean used = TscriptTdkLibraryProvider.usesBundledTdk(project);
        ApplicationManager.getApplication().invokeLater(() -> ApplicationManager.getApplication().runWriteAction(() ->
                AdditionalLibraryRootsListener.fireAdditionalLibraryChanged(project, TscriptTdkLibraryProvider.LIBRARY_NAME,
                        used ? List.of() : List.of(root), used ? List.of(root) : List.of(), TscriptTdkLibraryProvider.LIBRARY_NAME)),
                project.getDisposed());
    }
}
