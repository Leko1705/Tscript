package com.tscript.pkg;

import com.tscript.library.TscriptLibraries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;

/**
 * The downloads of the package manager, shared by all projects: {@code TSCRIPT_HOME/cache}. Every
 * version is downloaded once per machine; projects get copies of its files.
 * <pre>
 * cache/
 *   archives/&lt;sha256&gt;/            the package of a zip archive (registry, url), by the hash of the archive
 *   git/&lt;hash of url&gt;/&lt;commit&gt;/    the package of a commit of a git repository (without .git)
 *   tmp/                           unpacking, moved into place when complete
 * </pre>
 * An entry is the project directory of the package (with its {@code tscript.toml}). Entries are
 * named after what identifies their content (the hash of the archive, the commit), so they never
 * change; {@code tscript cache clean} removes them all.
 */
public final class PackageCache {

    private final Path root;

    public PackageCache(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public static PackageCache ofHome(Path home) {
        return new PackageCache(home.resolve(TscriptLibraries.CACHE_FOLDER));
    }

    public Path root() {
        return root;
    }

    private Path archiveEntry(String sha256) {
        return root.resolve("archives").resolve(sha256);
    }

    private Path gitEntry(String url, String commit) {
        return root.resolve("git").resolve(hash(url).substring(0, 16)).resolve(commit);
    }

    /** The package of an archive with the given hash, or null if it is not in the cache. */
    public Path archive(String sha256) {
        if (sha256 == null || !sha256.matches("[0-9a-f]{64}")) return null;
        Path entry = archiveEntry(sha256);
        return Files.isDirectory(entry) ? entry : null;
    }

    /**
     * Unpacks a zip archive into the cache.
     * @return the package
     */
    public Path putArchive(Path zip, String sha256) throws IOException {
        Path existing = archive(sha256);
        if (existing != null) return existing;
        Path temporary = temporary();
        try {
            Path project = Downloads.unzip(zip, temporary.resolve("unpacked"));
            return publish(project, archiveEntry(sha256));
        }
        finally {
            PackageStore.deleteRecursively(temporary);
        }
    }

    /** The package of a commit of a git repository, or null if it is not in the cache. */
    public Path git(String url, String commit) {
        if (commit == null || !commit.matches("[0-9a-f]{40}")) return null;
        Path entry = gitEntry(url, commit);
        return Files.isDirectory(entry) ? entry : null;
    }

    /**
     * Copies a checkout of a git repository (without {@code .git}) into the cache.
     * @return the package
     */
    public Path putGit(String url, String commit, Path project) throws IOException {
        Path existing = git(url, commit);
        if (existing != null) return existing;
        Path temporary = temporary();
        try {
            Path copy = temporary.resolve("checkout");
            try (Stream<Path> files = Files.walk(project)) {
                for (Path file : files.toList()) {
                    Path relative = project.relativize(file);
                    if (relative.getNameCount() > 0 && relative.getName(0).toString().equals(".git")) continue;
                    Path target = copy.resolve(relative.toString());
                    if (Files.isDirectory(file)) Files.createDirectories(target);
                    else Files.copy(file, target);
                }
            }
            return publish(copy, gitEntry(url, commit));
        }
        finally {
            PackageStore.deleteRecursively(temporary);
        }
    }

    /** Moves a complete entry into place (another process may have done it meanwhile). */
    private static Path publish(Path directory, Path entry) throws IOException {
        Files.createDirectories(entry.getParent());
        try {
            Files.move(directory, entry, StandardCopyOption.ATOMIC_MOVE);
        }
        catch (FileAlreadyExistsException | DirectoryNotEmptyException e) {
            // in the cache already
        }
        catch (AtomicMoveNotSupportedException e) {
            if (!Files.exists(entry)) Files.move(directory, entry);
        }
        return entry;
    }

    private Path temporary() throws IOException {
        Path tmp = root.resolve("tmp");
        Files.createDirectories(tmp);
        return Files.createTempDirectory(tmp, "entry");
    }

    /** Removes the cache. */
    public void clean() throws IOException {
        PackageStore.deleteRecursively(root);
    }

    /** The size of the cache in bytes. */
    public long size() throws IOException {
        if (!Files.isDirectory(root)) return 0;
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).mapToLong(f -> {
                try {
                    return Files.size(f);
                }
                catch (IOException e) {
                    return 0;
                }
            }).sum();
        }
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
