package com.tscript.intellij.tdk;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.library.LibraryException;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The library roots of the IDE: {@code $TSCRIPT_HOME/lib}, {@code $TSCRIPT_HOME/packages} and
 * {@code TSCRIPT_PATH} of the IDE's environment (or the system properties {@code tscript.home}
 * and {@code tscript.path}, e.g. set in the IDE's VM options); {@code TSCRIPT_HOME} defaults to
 * {@code ~/.tscript}. See {@link TscriptLibraries}.
 */
public final class TscriptLibraryRoots {

    private TscriptLibraryRoots() {
    }

    private record Cache(String key, TscriptLibraries libraries) {
    }

    private static volatile Cache cache;

    /** The library roots (cached until the variables or properties change). */
    public static @NotNull TscriptLibraries libraries() {
        String key = System.getProperty(TscriptLibraries.HOME_PROPERTY) + "\u0000" + System.getenv(TscriptLibraries.HOME_VARIABLE)
                + "\u0000" + System.getProperty(TscriptLibraries.PATH_PROPERTY) + "\u0000" + System.getenv(TscriptLibraries.PATH_VARIABLE)
                + "\u0000" + System.getProperty("user.home");
        Cache current = cache;
        if (current != null && current.key().equals(key)) return current.libraries();
        // without the tdk of the runtime: the plugin has its own (TscriptTdk)
        TscriptLibraries libraries = TscriptLibraries.fromEnvironment(false);
        cache = new Cache(key, libraries);
        return libraries;
    }

    /**
     * The library roots for a file: with the packages of its project ({@code <project>/.tscript/packages}
     * of the next {@code tscript.toml} above it), as the compiler and the runtime see them.
     * @param context a file or directory, or null for the roots of all projects
     */
    public static @NotNull TscriptLibraries libraries(@Nullable VirtualFile context) {
        Path projectDirectory = projectDirectory(context);
        return projectDirectory == null ? libraries() : TscriptLibraries.forProject(projectDirectory, false);
    }

    /** The directory of the next {@code tscript.toml} above a file, or null. */
    public static @Nullable Path projectDirectory(@Nullable VirtualFile context) {
        for (VirtualFile dir = context == null ? null : context.isDirectory() ? context : context.getParent(); dir != null; dir = dir.getParent()) {
            VirtualFile toml = dir.findChild(com.tscript.projectfile.ProjectFile.FILE_NAME);
            if (toml != null && !toml.isDirectory()) {
                if (!dir.isInLocalFileSystem()) return null;
                try {
                    return dir.toNioPath();
                }
                catch (UnsupportedOperationException e) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The packages of a project ({@code <project>/.tscript/packages}) in the VFS, or null if it has none. */
    public static @Nullable VirtualFile projectPackages(@NotNull VirtualFile projectFile) {
        VirtualFile dir = projectFile.getParent();
        VirtualFile folder = dir == null ? null : dir.findChild(TscriptLibraries.PROJECT_FOLDER);
        VirtualFile packages = folder == null ? null : folder.findChild(TscriptLibraries.PACKAGES_FOLDER);
        return packages != null && packages.isDirectory() ? packages : null;
    }

    /**
     * Whether a library root (normally {@code $TSCRIPT_HOME/lib}) has a tdk (the module
     * {@code threading}): it replaces the bundled tdk.
     */
    public static boolean providesTdk() {
        try {
            return libraries().findModule(TscriptTdk.MARKER_MODULE) != null;
        }
        catch (LibraryException e) {
            return true; // a tdk (twice): not the bundled one
        }
    }

    /** The roots in the VFS. */
    public static @NotNull List<VirtualFile> virtualRoots() {
        List<VirtualFile> result = new ArrayList<>();
        for (Path root : libraries().roots()) {
            VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(root);
            if (file != null && file.isDirectory()) result.add(file);
        }
        return result;
    }

    /**
     * The name of the module of a file of a library root without a {@code module} declaration,
     * e.g. {@code regex/__init__.tscript} is module {@code regex}; null for other files.
     */
    public static @Nullable String moduleNameOf(@Nullable VirtualFile file) {
        if (file == null || !file.isInLocalFileSystem()) return null;
        TscriptLibraries libraries = libraries(file);
        if (libraries.isEmpty()) return null;
        Path path;
        try {
            path = file.toNioPath();
        }
        catch (UnsupportedOperationException e) {
            return null; // e.g. an in-memory file
        }
        TscriptLibraries.LibraryModule module = libraries.moduleOf(path);
        return module == null ? null : module.name();
    }

    /**
     * The roots that includes are searched in after the directory of the including file, as by the
     * compiler: the library roots and, as the last one, the bundled tdk (unless a library root has a tdk).
     */
    public static @NotNull List<VirtualFile> includeRoots() {
        return includeRoots(null);
    }

    /** {@link #includeRoots()} for a file: with the packages of its project. */
    public static @NotNull List<VirtualFile> includeRoots(@Nullable VirtualFile context) {
        List<VirtualFile> roots = new ArrayList<>();
        for (Path root : libraries(context).roots()) {
            VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(root);
            if (file != null && file.isDirectory()) roots.add(file);
        }
        if (!providesTdk()) {
            VirtualFile tdk = TscriptTdkLibraryProvider.bundledRoot();
            if (tdk != null && !roots.contains(tdk)) roots.add(tdk);
        }
        return roots;
    }

    /**
     * The file of an include in the library roots or the bundled tdk (see {@link #includeRoots()}
     * and {@link TscriptLibraries#findInclude(String)}).
     */
    public static @Nullable VirtualFile findInclude(@NotNull String name) {
        return findInclude(name, null);
    }

    /** {@link #findInclude(String)} for a file: also in the packages of its project. */
    public static @Nullable VirtualFile findInclude(@NotNull String name, @Nullable VirtualFile context) {
        try {
            Path path = libraries(context).findInclude(name);
            if (path == null && !providesTdk()) path = new TscriptLibraries(List.of(TscriptTdk.getDirectory())).findInclude(name);
            return path == null ? null : LocalFileSystem.getInstance().findFileByNioFile(path);
        }
        catch (LibraryException | java.io.UncheckedIOException e) {
            return null;
        }
    }
}
