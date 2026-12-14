package com.tscript.intellij.project;

import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.tdk.TscriptLibraryRoots;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.PackageRegistry;
import com.tscript.pkg.PackageStore;
import com.tscript.pkg.ProjectEditor;
import com.tscript.pkg.Source;
import com.tscript.pkg.Version;
import com.tscript.pkg.VersionReq;
import com.tscript.projectfile.ProjectFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The [dependencies] of the project of a source file, for the checks of its imports: a package
 * that is imported, but not declared (it works here because it is installed globally, but not on
 * another machine), and a module that is not found, but is a package of the registry.
 *
 * @param projectFile the {@code tscript.toml} of the project
 * @param declared the names in its [dependencies]
 * @param installed the names of [dependencies] that {@code tscript install} installs (all but paths)
 */
public record TscriptProjectDependencies(@NotNull Path projectFile, @NotNull Set<String> declared, @NotNull Set<String> installed) {

    /** A dependency that can be added to [dependencies]: {@code name = value}. */
    public record Dependency(@NotNull String name, @NotNull String value) {
    }

    /**
     * The dependencies of the project of a file, or null if the file is no source of a project
     * (no {@code tscript.toml} above it, or a file of a library root, e.g. of an installed package).
     */
    public static @Nullable TscriptProjectDependencies of(@NotNull PsiFile file) {
        VirtualFile source = file.getOriginalFile().getVirtualFile();
        if (source == null || !source.isInLocalFileSystem()) return null;
        Path directory = TscriptLibraryRoots.projectDirectory(source);
        if (directory == null) return null;
        Path sourcePath;
        try {
            sourcePath = source.toNioPath();
        }
        catch (UnsupportedOperationException e) {
            return null;
        }
        if (sourcePath.startsWith(directory.resolve(TscriptLibraries.PROJECT_FOLDER))) return null;
        if (TscriptLibraryRoots.libraries(source).moduleOf(sourcePath) != null) return null;
        VirtualFile toml = source.getFileSystem().findFileByPath(directory.resolve(ProjectFile.FILE_NAME).toString());
        if (toml == null) return null;
        String text;
        var document = FileDocumentManager.getInstance().getCachedDocument(toml);
        try {
            text = document != null ? document.getText() : VfsUtilCore.loadText(toml);
        }
        catch (IOException e) {
            return null;
        }
        return parse(directory.resolve(ProjectFile.FILE_NAME), text);
    }

    /** The dependencies of a project file, or null if it is no valid TOML (nothing is reported then). */
    public static @Nullable TscriptProjectDependencies parse(@NotNull Path projectFile, @NotNull String text) {
        TomlParseResult toml = Toml.parse(text);
        if (toml.hasErrors()) return null;
        if (!(toml.get(List.of("dependencies")) instanceof TomlTable table)) return new TscriptProjectDependencies(projectFile, Set.of(), Set.of());
        Set<String> installed = new java.util.HashSet<>();
        for (String name : table.keySet()) {
            if (!(table.get(List.of(name)) instanceof TomlTable dependency && dependency.contains("path"))) installed.add(name);
        }
        return new TscriptProjectDependencies(projectFile, Set.copyOf(table.keySet()), Set.copyOf(installed));
    }

    public @NotNull Path projectDirectory() {
        return projectFile.getParent();
    }

    /**
     * The dependency to declare for an import of a module that is found in {@code moduleFile}: a
     * package that {@code tscript install} installed (into the project or globally) and that the
     * project does not declare. Null for modules of the project, builtins, packages copied into a
     * library root by hand and {@code TSCRIPT_PATH} (packages under development).
     */
    public @Nullable Dependency undeclared(@NotNull String packageName, @NotNull Path moduleFile) {
        if (declared.contains(packageName)) return null;
        Path home = TscriptLibraries.home();
        for (Path root : packageRoots(projectDirectory(), home)) {
            if (!moduleFile.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize())) continue;
            PackageStore.Installed installed = new PackageStore(root).get(packageName);
            if (installed == null) return null;
            return new Dependency(packageName, valueOf(installed));
        }
        return null;
    }

    private static List<Path> packageRoots(@NotNull Path projectDirectory, @Nullable Path home) {
        Path project = TscriptLibraries.projectPackages(projectDirectory);
        return home == null ? List.of(project) : List.of(project, home.resolve(TscriptLibraries.PACKAGES_FOLDER));
    }

    /** The value of [dependencies] for an installed package: its source, or its version for the registry. */
    private @NotNull String valueOf(@NotNull PackageStore.Installed installed) {
        Source source = installed.source();
        if (source == null || source instanceof Source.Registry) {
            Version version = installed.version() == null ? null : Version.tryParse(installed.version());
            return ProjectEditor.registryValue(version == null ? "*" : VersionReq.caretOf(version));
        }
        return ProjectEditor.sourceValue(source, projectDirectory());
    }

    /**
     * The dependency to declare for a module that is not found, if the registry has a package of
     * its name: its newest version that is not yanked. Null if the registry is not known (yet).
     */
    public @Nullable Dependency fromRegistry(@NotNull String packageName) {
        if (declared.contains(packageName) || !TscriptLibraries.isIdentifier(packageName)) return null;
        if (TscriptRegistryCache.state(packageName) != TscriptRegistryCache.State.KNOWN) return null;
        PackageRegistry.Entry entry = TscriptRegistryCache.entry(packageName);
        if (entry == null) return null;
        for (PackageRegistry.Release release : entry.versions().values()) { // newest first
            if (!release.yanked()) return new Dependency(packageName, ProjectEditor.registryValue(VersionReq.caretOf(release.version())));
        }
        return null;
    }
}
