package com.tscript.intellij.project;

import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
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
 * ({@code src/games/tetris.tscript} is {@code games.tetris}, {@code src/games/__init__.tscript} is {@code games}), as
 * is a file of the packages of the project ({@code .tscript/packages/colors/__init__.tscript} is {@code colors}).
 * A file in no source directory, or whose path names no module, is named after the file.
 * <p>
 * The source directories are found in the virtual file system (so that this also works for files that are not on
 * disk); the library roots are directories on disk.
 */
public final class TscriptModuleLocations {

    /** the source directories of the project files (canonical paths), with the modification stamp they were read at */
    private record Sources(long stamp, List<String> directories) {
    }

    private static final Map<String, Sources> SOURCES = new ConcurrentHashMap<>();

    private TscriptModuleLocations() {
    }

    /**
     * The module name the location of a file gives it, see {@link TscriptLibraries#moduleNameOf}; null if the file is in
     * no source directory or library root, or its path names no module.
     */
    public static @Nullable String moduleNameOf(@Nullable VirtualFile file) {
        if (file == null || file.isDirectory() || file.getParent() == null) return null;
        List<String> packages = packagesOf(file.getParent());
        if (packages == null) return null;
        String fileName = file.getName();
        if (!fileName.endsWith(TscriptLibraries.EXTENSION)) return null;
        List<String> segments = new ArrayList<>(packages);
        String base = fileName.substring(0, fileName.length() - TscriptLibraries.EXTENSION.length());
        if (!base.equals(TscriptLibraries.INIT)) segments.add(base);
        if (segments.isEmpty()) return null; // <src>/__init__.tscript
        for (String segment : segments) {
            if (!TscriptLibraries.isIdentifier(segment) || segment.equals(TscriptLibraries.INIT)) return null;
        }
        return String.join(".", segments);
    }

    /**
     * The packages of a directory, e.g. {@code [games, levels]} for {@code src/games/levels}: its path in the source
     * directory or library root it is in. Empty for the source directory itself; null if it is in none.
     */
    public static @Nullable List<String> packagesOf(@NotNull VirtualFile directory) {
        String path = FileUtil.toCanonicalPath(directory.getPath());
        // the source directories of the nearest project file win
        for (VirtualFile ancestor = directory; ancestor != null; ancestor = ancestor.getParent()) {
            VirtualFile toml = ancestor.findChild(TscriptProjectFiles.FILE_NAME);
            if (toml == null || toml.isDirectory()) continue;
            for (String src : sourceDirectories(toml)) {
                List<String> relative = relative(src, path);
                if (relative != null) return relative;
            }
            // the packages of the project, installed by 'tscript install' (<project>/.tscript/packages)
            String packages = FileUtil.toCanonicalPath(ancestor.getPath() + "/" + TscriptLibraries.PROJECT_FOLDER + "/" + TscriptLibraries.PACKAGES_FOLDER);
            List<String> relative = relative(packages, path);
            if (relative != null) return relative;
            break; // in the project, but not in its sources
        }
        Path nio = nioPath(directory);
        if (nio == null) return null;
        for (Path root : TscriptLibraryRoots.libraries().roots()) {
            List<String> relative = relative(FileUtil.toCanonicalPath(root.toAbsolutePath().normalize().toString()),
                    FileUtil.toCanonicalPath(nio.toString()));
            if (relative != null) return relative;
        }
        return null;
    }

    /** The parts of {@code path} below {@code root} (both canonical), empty for the root itself, or null if it is not inside. */
    private static @Nullable List<String> relative(@NotNull String root, @NotNull String path) {
        if (!FileUtil.isAncestor(root, path, false)) return null;
        List<String> result = new ArrayList<>();
        String rest = path.length() > root.length() ? path.substring(root.length()) : "";
        for (String segment : rest.split("/")) {
            if (!segment.isEmpty()) result.add(segment);
        }
        return result;
    }

    /**
     * The source directories of a project file ({@code src} of [package], default {@code src}) as canonical paths,
     * cached until it changes.
     */
    public static @NotNull List<String> sourceDirectories(@NotNull VirtualFile toml) {
        VirtualFile directory = toml.getParent();
        if (directory == null) return List.of();
        long stamp = toml.getModificationStamp();
        Sources cached = SOURCES.get(toml.getPath());
        if (cached != null && cached.stamp() == stamp) return cached.directories();
        List<String> directories = read(toml, directory.getPath());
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
        List<String> current = sourceDirectories(toml);
        return old == null || !old.directories().equals(current);
    }

    private static @NotNull List<String> read(@NotNull VirtualFile toml, @NotNull String directory) {
        // the saved file, as the runtime reads it (and the cache follows its modification stamp)
        String text;
        try {
            text = VfsUtilCore.loadText(toml);
        }
        catch (java.io.IOException e) {
            text = null;
        }
        List<String> result = new ArrayList<>();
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

    private static void add(List<String> result, String directory, String src) {
        String path = src.replace('\\', '/');
        String canonical = FileUtil.toCanonicalPath(path.startsWith("/") || path.matches("[A-Za-z]:/.*") ? path : directory + "/" + path);
        if (canonical != null) result.add(canonical);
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
