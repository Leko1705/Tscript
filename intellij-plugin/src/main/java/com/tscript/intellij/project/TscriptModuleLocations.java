package com.tscript.intellij.project;

import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.library.TscriptLibraries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The names that the location of a file gives its module, as the runtime names them: a file in a source directory
 * ({@code src} of the nearest {@code tscript.toml}) or in a library root is named after its path in it
 * ({@code src/games/tetris.tscript} is {@code games.tetris}, {@code src/games/__init__.tscript} is {@code games}).
 * A file in no source directory, or whose path names no module, is named after the file.
 */
public final class TscriptModuleLocations {

    /** the source directories of the project files, with the modification stamp they were read at */
    private record Sources(long stamp, List<Path> directories) {
    }

    private static final Map<String, Sources> SOURCES = new ConcurrentHashMap<>();

    private TscriptModuleLocations() {
    }

    /**
     * The module name the location of a file gives it, see {@link TscriptLibraries#moduleNameOf}; null if the file is in
     * no source directory or library root, or its path names no module.
     */
    public static @Nullable String moduleNameOf(@Nullable VirtualFile file) {
        if (file == null || file.isDirectory()) return null;
        Path path = nioPath(file);
        if (path == null) return null;
        Path root = sourceRootOf(file, path);
        return root == null ? null : TscriptLibraries.moduleNameOf(root, path);
    }

    /**
     * The packages of a directory, e.g. {@code [games, levels]} for {@code src/games/levels}: its path in the source
     * directory or library root it is in. Empty for the source directory itself; null if it is in none.
     */
    public static @Nullable List<String> packagesOf(@NotNull VirtualFile directory) {
        Path path = nioPath(directory);
        if (path == null) return null;
        Path root = sourceRootOf(directory, path);
        if (root == null) return null;
        List<String> result = new ArrayList<>();
        for (Path segment : root.relativize(path)) {
            String name = segment.toString();
            if (!name.isEmpty()) result.add(name);
        }
        return result;
    }

    /** The source directory or library root that a file (or directory) is in: the source directories of the nearest project file win. */
    private static @Nullable Path sourceRootOf(@NotNull VirtualFile file, @NotNull Path path) {
        for (VirtualFile ancestor = file.isDirectory() ? file : file.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            VirtualFile toml = ancestor.findChild(TscriptProjectFiles.FILE_NAME);
            if (toml == null || toml.isDirectory()) continue;
            for (Path src : sourceDirectories(toml)) {
                if (path.startsWith(src)) return src;
            }
            break; // in the project, but not in its sources
        }
        for (Path root : TscriptLibraryRoots.libraries().roots()) {
            Path normalized = root.toAbsolutePath().normalize();
            if (path.startsWith(normalized)) return normalized;
        }
        return null;
    }

    /** The source directories of a project file ({@code src} of [package], default {@code src}), cached until it changes. */
    public static @NotNull List<Path> sourceDirectories(@NotNull VirtualFile toml) {
        Path file = nioPath(toml);
        if (file == null || file.getParent() == null) return List.of();
        long stamp = toml.getModificationStamp();
        Sources cached = SOURCES.get(toml.getPath());
        if (cached != null && cached.stamp() == stamp) return cached.directories();
        List<Path> directories = read(toml, file.getParent());
        SOURCES.put(toml.getPath(), new Sources(stamp, directories));
        return directories;
    }

    /**
     * Reads the source directories of a project file again.
     * @return whether they changed (or the file was added or removed), so that the module names of its files changed
     */
    public static boolean refresh(@NotNull String tomlPath, @Nullable VirtualFile toml) {
        Sources old = SOURCES.remove(tomlPath);
        if (toml == null || !toml.isValid()) return old != null;
        List<Path> current = sourceDirectories(toml);
        return old == null || !old.directories().equals(current);
    }

    private static @NotNull List<Path> read(@NotNull VirtualFile toml, @NotNull Path directory) {
        // the saved file, as the runtime reads it (and the cache follows its modification stamp)
        String text;
        try {
            text = com.intellij.openapi.vfs.VfsUtilCore.loadText(toml);
        }
        catch (java.io.IOException e) {
            text = null;
        }
        List<Path> result = new ArrayList<>();
        if (text != null) {
            Object src = org.tomlj.Toml.parse(text).get(List.of("package", "src"));
            if (src instanceof String s) add(result, directory, s);
            else if (src instanceof org.tomlj.TomlArray array) {
                for (Object element : array.toList()) if (element instanceof String s) add(result, directory, s);
            }
        }
        if (result.isEmpty()) add(result, directory, "src");
        return List.copyOf(result);
    }

    private static void add(List<Path> result, Path directory, String src) {
        try {
            result.add(directory.resolve(src).toAbsolutePath().normalize());
        }
        catch (java.nio.file.InvalidPathException ignored) {
        }
    }

    private static @Nullable Path nioPath(@NotNull VirtualFile file) {
        if (!file.isInLocalFileSystem()) return null;
        try {
            return file.toNioPath().toAbsolutePath().normalize();
        }
        catch (UnsupportedOperationException | java.nio.file.InvalidPathException e) {
            return null;
        }
    }
}
