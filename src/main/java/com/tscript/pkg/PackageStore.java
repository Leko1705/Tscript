package com.tscript.pkg;

import com.tscript.library.TscriptLibraries;
import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * The installed packages: {@code TSCRIPT_HOME/packages}. The package manager keeps for each package
 * it installed, in {@code packages/.installed/<name>/}:
 * <pre>
 * tscript.toml   the project file of the package (its version and dependencies)
 * source.toml    where it came from: source = "registry+https://...", sha256 = "...", commit = "..."
 * files.txt      the installed files, relative to packages/ (removed by an uninstallation)
 * </pre>
 * Packages that were copied into {@code packages/} by hand have none: they are left alone.
 */
public final class PackageStore {

    public static final String SOURCE_FILE = "source.toml";
    public static final String FILES_FILE = "files.txt";
    /** the work directory of installations (downloads, staged files) in {@code packages/} */
    public static final String WORK_FOLDER = ".tmp";

    /**
     * A package installed by the package manager.
     * @param source where it came from, or null if that is not known
     * @param sha256 the hash of its archive (of the registry or a url), or null
     * @param commit the commit (of git), or null
     * @param files the installed files relative to the package root
     * @param manifest its project file
     */
    public record Installed(String name, String version, Source source, String sha256, String commit,
                            List<String> files, ProjectFile.Manifest manifest) {
    }

    private final Path root;
    private final boolean ofProject;

    /** @param root the package root, e.g. {@code TSCRIPT_HOME/packages} */
    public PackageStore(Path root) {
        this(root, false);
    }

    private PackageStore(Path root, boolean ofProject) {
        this.root = root.toAbsolutePath().normalize();
        this.ofProject = ofProject;
    }

    /** The packages for all projects: {@code TSCRIPT_HOME/packages}. */
    public static PackageStore ofHome(Path home) {
        return new PackageStore(home.resolve(TscriptLibraries.PACKAGES_FOLDER));
    }

    /** The packages of a project: {@code <project>/.tscript/packages}. */
    public static PackageStore ofProject(Path projectDirectory) {
        return new PackageStore(TscriptLibraries.projectPackages(projectDirectory), true);
    }

    /** Whether these are the packages of a project. */
    public boolean isOfProject() {
        return ofProject;
    }

    public Path root() {
        return root;
    }

    private Path metadata(String name) {
        return root.resolve(TscriptLibraries.INSTALLED_FOLDER).resolve(name);
    }

    /** The package, or null if the package manager did not install it. */
    public Installed get(String name) {
        Path metadata = metadata(name);
        Path toml = metadata.resolve(ProjectFile.FILE_NAME);
        if (!Files.isRegularFile(toml)) return null;
        ProjectFile.Manifest manifest;
        try {
            manifest = ProjectFile.readManifest(toml);
        }
        catch (InvalidProjectFileException e) {
            manifest = null;
        }
        Source source = null;
        String sha256 = null, commit = null;
        try {
            Path sourceFile = metadata.resolve(SOURCE_FILE);
            if (Files.isRegularFile(sourceFile)) {
                TomlParseResult result = Toml.parse(sourceFile);
                source = Source.parse(result.getString("source"));
                sha256 = result.getString("sha256");
                commit = result.getString("commit");
            }
        }
        catch (IOException | RuntimeException ignored) {
            // unknown source: installed again when needed
        }
        List<String> files = List.of();
        try {
            Path list = metadata.resolve(FILES_FILE);
            if (Files.isRegularFile(list)) files = Files.readAllLines(list).stream().filter(l -> !l.isBlank()).toList();
        }
        catch (IOException ignored) {
            // nothing to remove
        }
        String version = manifest != null ? manifest.info().version() : TscriptLibraries.installedVersion(root, name);
        return new Installed(name, version, source, sha256, commit, files, manifest);
    }

    /** The packages the package manager installed, by name. */
    public SortedMap<String, Installed> list() {
        SortedMap<String, Installed> result = new TreeMap<>();
        Path folder = root.resolve(TscriptLibraries.INSTALLED_FOLDER);
        if (!Files.isDirectory(folder)) return result;
        try (Stream<Path> children = Files.list(folder)) {
            for (Path child : children.toList()) {
                String name = child.getFileName().toString();
                Installed installed = get(name);
                if (installed != null) result.put(name, installed);
            }
        }
        catch (IOException ignored) {
            // none
        }
        return result;
    }

    /** The packages and modules in {@code packages/} that the package manager did not install. */
    public SortedSet<String> unmanaged() {
        SortedSet<String> result = new TreeSet<>();
        TscriptLibraries libraries = new TscriptLibraries(List.of(root));
        for (String name : libraries.availablePackages().keySet()) {
            if (get(name) == null) result.add(name);
        }
        return result;
    }

    /** Whether {@code packages/} has a package or module of the name that the package manager did not install. */
    public boolean hasUnmanaged(String name) {
        if (get(name) != null) return false;
        return Files.exists(root.resolve(name)) || Files.exists(root.resolve(name + TscriptLibraries.EXTENSION))
                || Files.exists(root.resolve(name + ".jar"));
    }

    /** A new directory for the work of an installation, in {@code packages/.tmp} (on the file system of the packages). */
    public Path createWorkDirectory() throws IOException {
        Path work = root.resolve(WORK_FOLDER);
        Files.createDirectories(work);
        if (ofProject) {
            // <project>/.tscript is no part of the project's sources: git leaves it out (as uv does with .venv)
            Path ignore = root.getParent().resolve(".gitignore");
            if (!Files.exists(ignore)) Files.writeString(ignore, "# the packages of the project, installed by 'tscript install'\n*\n");
        }
        return Files.createTempDirectory(work, "install");
    }

    /** A package that is ready to be installed: its files are copied to a staging directory. */
    public record Staged(PackageLayout layout, Path stage, Path projectFile, Source source, String sha256, String commit) {
    }

    /** Copies the files of a package to a staging directory in the work directory. */
    public Staged stage(PackageLayout layout, Path projectFile, Source source, String sha256, String commit, Path work) throws IOException {
        Path stage = Files.createTempDirectory(work, "stage-" + layout.name());
        for (Map.Entry<String, Path> file : layout.files().entrySet()) {
            Path target = stage.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.copy(file.getValue(), target, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.copy(projectFile, stage.resolve(".tscript.toml"), StandardCopyOption.REPLACE_EXISTING);
        return new Staged(layout, stage, projectFile, source, sha256, commit);
    }

    /**
     * Installs a staged package: removes the old installation of the name and moves the files in.
     * @param replaceUnmanaged whether a package of the name that was not installed by the package manager is replaced
     */
    public void commit(Staged staged, boolean replaceUnmanaged) throws IOException {
        String name = staged.layout().name();
        if (hasUnmanaged(name)) {
            if (!replaceUnmanaged) throw new IOException(root.resolve(name) + " was not installed by 'tscript install': remove it or use --force");
            deleteRecursively(root.resolve(name));
            Files.deleteIfExists(root.resolve(name + TscriptLibraries.EXTENSION));
            Files.deleteIfExists(root.resolve(name + ".jar"));
        }
        else {
            removeFiles(name);
        }
        for (String file : staged.layout().files().keySet()) {
            Path target = root.resolve(file);
            Files.createDirectories(target.getParent());
            Files.move(staged.stage().resolve(file), target, StandardCopyOption.REPLACE_EXISTING);
        }
        Path metadata = metadata(name);
        deleteRecursively(metadata);
        Files.createDirectories(metadata);
        Files.move(staged.stage().resolve(".tscript.toml"), metadata.resolve(ProjectFile.FILE_NAME));
        StringBuilder source = new StringBuilder("# where the package came from (written by tscript install)\n");
        source.append("source = ").append(LockFile.quote(staged.source().key())).append('\n');
        if (staged.sha256() != null) source.append("sha256 = ").append(LockFile.quote(staged.sha256())).append('\n');
        if (staged.commit() != null) source.append("commit = ").append(LockFile.quote(staged.commit())).append('\n');
        Files.writeString(metadata.resolve(SOURCE_FILE), source);
        Files.write(metadata.resolve(FILES_FILE), staged.layout().files().keySet());
        deleteRecursively(staged.stage());
    }

    /**
     * Removes a package that the package manager installed.
     * @return false if it was not installed by the package manager
     */
    public boolean uninstall(String name) throws IOException {
        if (get(name) == null) return false;
        removeFiles(name);
        deleteRecursively(metadata(name));
        return true;
    }

    /** Removes the files of an installed package (and the folders they leave empty). */
    private void removeFiles(String name) throws IOException {
        Installed installed = get(name);
        if (installed == null) return;
        Set<Path> folders = new TreeSet<>(Comparator.reverseOrder());
        for (String file : installed.files()) {
            Path path = root.resolve(file).normalize();
            if (!path.startsWith(root) || path.equals(root)) continue;
            Files.deleteIfExists(path);
            for (Path parent = path.getParent(); parent != null && !parent.equals(root) && parent.startsWith(root); parent = parent.getParent()) {
                folders.add(parent);
            }
        }
        for (Path folder : folders) {
            try {
                Files.deleteIfExists(folder);
            }
            catch (DirectoryNotEmptyException ignored) {
                // files that are not of the package
            }
        }
    }

    static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
