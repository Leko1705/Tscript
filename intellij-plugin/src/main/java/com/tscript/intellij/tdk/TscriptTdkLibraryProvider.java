package com.tscript.intellij.tdk;

import com.intellij.navigation.ItemPresentation;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.roots.AdditionalLibraryRootsProvider;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.roots.SyntheticLibrary;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.project.TscriptProjectFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.io.IOException;
import java.nio.file.Path;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Shows the bundled Tscript Development Kit under "External Libraries" of projects that use it
 * (a project file without a tdk of its own), so that its modules (e.g. {@code threading}) are resolved,
 * completed and navigable, without being part of the project's files.
 */
public class TscriptTdkLibraryProvider extends AdditionalLibraryRootsProvider {

    public static final String LIBRARY_NAME = "Tscript Development Kit";

    /** the name of the library of {@code TSCRIPT_HOME} and {@code TSCRIPT_PATH} */
    public static final String LIBRARY_ROOTS_NAME = "Tscript Libraries";

    /** the name of the library of the packages of a project ({@code <project>/.tscript/packages}) */
    public static final String PROJECT_PACKAGES_NAME = "Tscript Packages";

    @Override
    public @NotNull Collection<SyntheticLibrary> getAdditionalProjectLibraries(@NotNull Project project) {
        List<SyntheticLibrary> result = new java.util.ArrayList<>();
        // the packages of each project, installed by 'tscript install'
        for (VirtualFile projectFile : findProjectFiles(project)) {
            VirtualFile packages = TscriptLibraryRoots.projectPackages(projectFile);
            if (packages != null) {
                String owner = projectFile.getParent() != null ? projectFile.getParent().getName() : projectFile.getPath();
                result.add(new TdkLibrary(packages, PROJECT_PACKAGES_NAME + " (" + owner + ")"));
            }
        }
        // the modules of TSCRIPT_HOME and TSCRIPT_PATH, which every project can import
        for (VirtualFile root : TscriptLibraryRoots.virtualRoots()) {
            result.add(new TdkLibrary(root, LIBRARY_ROOTS_NAME + " (" + root.getPresentableUrl() + ")"));
        }
        if (usesBundledTdk(project)) {
            VirtualFile root = bundledRoot();
            if (root != null) result.add(new TdkLibrary(root, LIBRARY_NAME));
        }
        return result;
    }

    @Override
    public @NotNull Collection<VirtualFile> getRootsToWatch(@NotNull Project project) {
        List<VirtualFile> result = new java.util.ArrayList<>(TscriptLibraryRoots.virtualRoots());
        for (VirtualFile projectFile : findProjectFiles(project)) {
            VirtualFile packages = TscriptLibraryRoots.projectPackages(projectFile);
            if (packages != null) result.add(packages);
        }
        VirtualFile root = bundledRoot();
        if (root != null) result.add(root);
        return result;
    }

    /** The bundled tdk in the VFS; {@code null} until it is extracted and refreshed (see {@link TscriptTdkStartupActivity}). */
    static @Nullable VirtualFile bundledRoot() {
        try {
            return LocalFileSystem.getInstance().findFileByNioFile(TscriptTdk.getDirectory());
        }
        catch (UncheckedIOException e) {
            return null;
        }
    }

    /** Whether a project file at the top of the project does not add a tdk of its own. */
    public static boolean usesBundledTdk(@NotNull Project project) {
        if (TscriptLibraryRoots.providesTdk()) return false;
        for (VirtualFile projectFile : findProjectFiles(project)) {
            if (!TscriptTdk.hasOwnTdk(nioPath(projectFile), TscriptProjectFiles.text(projectFile))) return true;
        }
        return false;
    }

    /** The path of a file; for files that are not local (e.g. of tests) a path like it. */
    private static Path nioPath(VirtualFile file) {
        try {
            return file.toNioPath();
        }
        catch (UnsupportedOperationException e) {
            return Path.of(file.getPath());
        }
    }

    /** The project files ({@code tscript.toml}) in the content roots and the project directory. */
    public static @NotNull Set<VirtualFile> projectFiles(@NotNull Project project) {
        return findProjectFiles(project);
    }

    /** The project files ({@code tscript.toml}) in the content roots and the project directory. */
    static @NotNull Set<VirtualFile> findProjectFiles(@NotNull Project project) {
        Set<VirtualFile> dirs = new LinkedHashSet<>(List.of(ProjectRootManager.getInstance(project).getContentRoots()));
        VirtualFile base = ProjectUtil.guessProjectDir(project);
        if (base != null) dirs.add(base);
        Set<VirtualFile> result = new LinkedHashSet<>();
        for (VirtualFile dir : dirs) {
            if (!dir.isValid() || !dir.isDirectory()) continue;
            for (VirtualFile child : dir.getChildren()) {
                if (TscriptProjectFiles.isProjectFile(child)) result.add(child);
            }
        }
        return result;
    }

    /** The bundled tdk or a library root as a library. */
    static final class TdkLibrary extends SyntheticLibrary implements ItemPresentation {

        private final VirtualFile root;
        private final String name;

        TdkLibrary(@NotNull VirtualFile root, @NotNull String name) {
            // the metadata of the package manager (packages/.installed) is no part of the library
            super("tscript-library:" + root.getPath(), (isDirectory, fileName, isRoot, isStrictRootChild, hasParentNotRoot) ->
                    isDirectory && (com.tscript.library.TscriptLibraries.INSTALLED_FOLDER.equals(fileName)
                            || com.tscript.pkg.PackageStore.WORK_FOLDER.equals(fileName)));
            this.root = root;
            this.name = name;
        }

        @Override
        public @NotNull Collection<VirtualFile> getSourceRoots() {
            return List.of(root);
        }

        @Override
        public @NotNull String getPresentableText() {
            return name;
        }

        @Override
        public @Nullable Icon getIcon(boolean unused) {
            return TscriptIcons.FILE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof TdkLibrary other && root.equals(other.root);
        }

        @Override
        public int hashCode() {
            return Objects.hash(root);
        }
    }
}
