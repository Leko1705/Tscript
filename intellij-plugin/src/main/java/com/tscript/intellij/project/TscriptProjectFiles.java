package com.tscript.intellij.project;

import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.tscript.projectfile.ProjectFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The project files {@code tscript.toml}. The settings the IDE needs are read without the runtime's checks, so that they are found
 * while the file is edited and even if it is (still) invalid.
 */
public final class TscriptProjectFiles {

    /** {@code tscript.toml} */
    public static final String FILE_NAME = ProjectFile.FILE_NAME;

    private TscriptProjectFiles() {
    }

    /** Whether the file is a project file, a {@code tscript.toml}. */
    public static boolean isProjectFile(@Nullable VirtualFile file) {
        return isToml(file);
    }

    /** Whether the file is a {@code tscript.toml}. */
    public static boolean isToml(@Nullable VirtualFile file) {
        return file != null && !file.isDirectory() && FILE_NAME.equals(file.getName());
    }

    /** Whether the path is of a project file. */
    public static boolean isProjectFilePath(@NotNull String path) {
        return path.endsWith("/" + FILE_NAME) || path.endsWith("\\" + FILE_NAME) || path.equals(FILE_NAME);
    }

    /** The project files of the project (in its content). */
    public static @NotNull List<VirtualFile> findAll(@NotNull Project project) {
        GlobalSearchScope scope = GlobalSearchScope.projectScope(project);
        return new ArrayList<>(FilenameIndex.getVirtualFilesByName(FILE_NAME, scope));
    }

    /** The module the project file runs ({@code main} of [run]), or null. */
    public static @Nullable String mainModule(@NotNull Project project, @NotNull VirtualFile file) {
        if (!isToml(file)) return null;
        TomlParseResult toml = parse(file);
        return toml == null ? null : string(toml, "run", "main");
    }

    /** Whether the project file switches the style checks on ({@code checkstyle} of [build]). */
    public static boolean isCheckstyleEnabled(@NotNull Project project, @NotNull VirtualFile file) {
        if (!isToml(file)) return false;
        TomlParseResult toml = parse(file);
        return toml != null && toml.get(List.of("build", "checkstyle")) instanceof Boolean on && on;
    }

    /**
     * The directories of the dependencies of paths of a {@code tscript.toml}
     * ({@code mylib = { path = "../mylib" }}), resolved against its directory.
     */
    public static @NotNull Set<Path> pathDependencies(@NotNull Path tomlFile, @Nullable String text) {
        Set<Path> result = new LinkedHashSet<>();
        TomlParseResult toml;
        try {
            toml = text != null ? Toml.parse(text) : Toml.parse(tomlFile);
        }
        catch (IOException e) {
            return result;
        }
        if (!(toml.get(List.of("dependencies")) instanceof TomlTable dependencies)) return result;
        Path directory = tomlFile.toAbsolutePath().getParent();
        for (String name : dependencies.keySet()) {
            if (dependencies.get(List.of(name)) instanceof TomlTable dependency
                    && dependency.get(List.of("path")) instanceof String path) {
                result.add(directory.resolve(path).normalize());
            }
        }
        return result;
    }

    /**
     * The source directories of a project in a directory: {@code src} of the [package] of its
     * {@code tscript.toml} (default {@code src}), or the directory itself if it has no project
     * file (a package folder).
     */
    public static @NotNull List<Path> sourceDirectories(@NotNull Path directory) {
        Path toml = directory.resolve(FILE_NAME);
        if (!Files.isRegularFile(toml)) return List.of(directory);
        List<Path> result = new ArrayList<>();
        try {
            Object src = Toml.parse(toml).get(List.of("package", "src"));
            if (src instanceof String s) result.add(directory.resolve(s).normalize());
            else if (src instanceof org.tomlj.TomlArray array) {
                for (Object element : array.toList()) if (element instanceof String s) result.add(directory.resolve(s).normalize());
            }
        }
        catch (IOException ignored) {
        }
        if (result.isEmpty()) result.add(directory.resolve("src"));
        return result;
    }

    /** The text of the file: of its document if it is open (unsaved changes), else of the file. */
    public static @Nullable String text(@NotNull VirtualFile file) {
        var document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document != null) return document.getText();
        try {
            return VfsUtilCore.loadText(file);
        }
        catch (IOException e) {
            return null;
        }
    }

    private static @Nullable TomlParseResult parse(@NotNull VirtualFile file) {
        String text = text(file);
        return text == null ? null : Toml.parse(text);
    }

    private static @Nullable String string(@NotNull TomlParseResult toml, String table, String key) {
        return toml.get(List.of(table, key)) instanceof String s ? s : null;
    }
}
