package com.tscript.pkg;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The packages of a project: {@code <project>/.tscript/packages} holds exactly what its
 * {@code tscript.toml} requires, in the versions of its {@code tscript.lock}. Used by
 * {@code tscript install}, {@code tscript run} (before it runs, like {@code uv run}) and the IDE.
 */
public final class ProjectPackages {

    private ProjectPackages() {
    }

    /** The package manager of a project: it installs into {@code <project>/.tscript/packages}. */
    public static PackageManager manager(Path home, Path projectFile, String registryUrl, PrintStream out) {
        return new PackageManager(home, PackageStore.ofProject(projectFile.toAbsolutePath().normalize().getParent()),
                new PackageRegistry(registryUrl), out);
    }

    /**
     * Installs exactly the packages that a project requires (versions of its {@code tscript.lock}
     * first) and writes its lock file. Nothing is downloaded, not even the registry is read, if the
     * installed packages match.
     * @param extra further requirements (of the command line)
     * @param except dependencies of the project file that are left out (replaced by {@code extra})
     * @return the packages of the resolution
     */
    public static List<PackageManager.Resolved> sync(PackageManager manager, Path projectFile, List<PackageManager.Requirement> extra,
                                                     Set<String> except, PrintStream out) throws PackageException, IOException {
        Path lockFile = projectFile.resolveSibling(LockFile.FILE_NAME);
        manager.lock(LockFile.read(lockFile));
        List<PackageManager.Requirement> roots = new ArrayList<>(manager.requirementsOf(projectFile, except));
        roots.addAll(extra);
        List<PackageManager.Resolved> resolved = manager.install(roots, true);
        writeLock(lockFile, resolved, out);
        return resolved;
    }

    /** Writes the lock file of a resolution, if it changed. */
    public static void writeLock(Path file, List<PackageManager.Resolved> resolved, PrintStream out) throws IOException {
        SortedMap<String, LockFile.Locked> packages = new TreeMap<>();
        for (PackageManager.Resolved r : resolved) {
            if (r.builtin()) continue;
            packages.put(r.name(), new LockFile.Locked(r.name(), r.version() != null ? r.version() : "", r.source().key(),
                    r.sha256(), r.commit(), r.dependencies()));
        }
        if (packages.isEmpty() && !Files.exists(file)) return;
        LockFile old = Files.isRegularFile(file) ? LockFile.read(file) : null;
        LockFile lock = new LockFile(packages);
        if (lock.equals(old)) return;
        lock.write(file);
        out.println((old == null ? "wrote " : "updated ") + file);
    }
}
