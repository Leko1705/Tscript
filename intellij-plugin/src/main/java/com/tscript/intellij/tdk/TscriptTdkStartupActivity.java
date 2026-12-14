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
            firePackagesChanged(project);
        });
    }

    /**
     * Tells the IDE that the packages of the projects ({@code <project>/.tscript/packages}) changed, so that it asks
     * {@link TscriptTdkLibraryProvider} again and indexes them. Loads the folders {@code .tscript} into the VFS, so
     * that the packages folder is reported when {@code tscript install} creates it later.
     */
    public static void firePackagesChanged(@NotNull Project project) {
        ApplicationManager.getApplication().invokeLater(() -> {
            List<VirtualFile> roots = new java.util.ArrayList<>();
            for (VirtualFile projectFile : TscriptTdkLibraryProvider.projectFiles(project)) {
                VirtualFile directory = projectFile.getParent();
                VirtualFile folder = directory == null ? null : directory.findChild(com.tscript.library.TscriptLibraries.PROJECT_FOLDER);
                if (folder != null && folder.isDirectory()) folder.getChildren();
                VirtualFile packages = TscriptLibraryRoots.projectPackages(projectFile);
                if (packages != null) roots.add(packages);
            }
            ApplicationManager.getApplication().runWriteAction(() ->
                    AdditionalLibraryRootsListener.fireAdditionalLibraryChanged(project, TscriptTdkLibraryProvider.PROJECT_PACKAGES_NAME,
                            List.of(), roots, TscriptTdkLibraryProvider.PROJECT_PACKAGES_NAME));
        }, project.getDisposed());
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
