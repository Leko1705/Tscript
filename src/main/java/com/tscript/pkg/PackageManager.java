package com.tscript.pkg;

import com.tscript.library.BundledTdk;
import com.tscript.library.TscriptLibraries;
import com.tscript.projectfile.InvalidProjectFileException;
import com.tscript.projectfile.ProjectFile;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Resolves the dependencies of a project (or of the packages of the command line) and installs
 * them into {@code TSCRIPT_HOME/packages}, see {@code hotwo/packages.md}.
 * <p>
 * Resolution: all requirements of a package must name the same source and are matched together
 * (there is one version of each package, as in Python's {@code site-packages}). Of the versions
 * of the registry that match, the one of {@code tscript.lock} is taken, else the installed one,
 * else the newest that is not yanked ({@link #upgrade} skips the first two). A package of git or
 * a url has the version of its {@code tscript.toml}. The dependencies of the chosen versions are
 * added and the choice is repeated until nothing changes.
 * <p>
 * Installation: every package that is not installed yet is downloaded, checked (hash, name,
 * version, layout) and staged first; only then the packages are moved into place, so that a
 * failing download changes nothing.
 */
public final class PackageManager {

    /**
     * A requirement of a package.
     * @param version the required versions ({@link VersionReq#ANY} for any)
     * @param requiredBy who requires it, for messages (a package or "the command line")
     */
    public record Requirement(String name, VersionReq version, Source source, String requiredBy) {
    }

    /**
     * A package of a resolution.
     * @param version its version (null for a builtin module, or a package without a version)
     * @param builtin whether it is a builtin module (nothing is installed)
     * @param installedNow whether it was installed by this run (else it was installed already)
     */
    public record Resolved(String name, String version, Source source, boolean builtin, boolean installedNow,
                           String sha256, String commit, List<String> dependencies) {
    }

    private enum Kind {BUILTIN, INSTALLED, NEW}

    /** A downloaded package. */
    private record Fetched(Path project, ProjectFile.Manifest manifest, String sha256, String commit) {
    }

    private record Choice(String name, Source source, Kind kind, String version, List<Requirement> dependencies,
                          String sha256, String commit, PackageRegistry.Release release, Fetched fetched) {
    }

    private final PackageStore store;
    private final PackageRegistry registry;
    private final PackageCache cache;
    private final TscriptLibraries builtins;
    private final PrintStream out;

    private boolean force;
    private boolean offline;
    private boolean verbose = true;
    private boolean upgradeAll;
    private Set<String> upgrade = Set.of();
    private LockFile lock;

    private Path work;
    private final Map<String, Fetched> fetched = new HashMap<>();

    /**
     * @param home the Tscript home ({@code TSCRIPT_HOME})
     * @param registry the registry of packages without a source
     * @param out where progress is reported
     */
    public PackageManager(Path home, PackageRegistry registry, PrintStream out) {
        this(home, PackageStore.ofHome(home), registry, out);
    }

    /**
     * @param home the Tscript home ({@code TSCRIPT_HOME}): its builtins and its cache
     * @param store where the packages are installed: the packages of a project or of the home
     * @param registry the registry of packages without a source
     * @param out where progress is reported
     */
    public PackageManager(Path home, PackageStore store, PackageRegistry registry, PrintStream out) {
        this.store = store;
        this.cache = PackageCache.ofHome(home);
        this.registry = registry;
        this.out = out;
        List<Path> builtinRoots = new ArrayList<>();
        builtinRoots.add(home.resolve(TscriptLibraries.BUILTINS_FOLDER));
        builtinRoots.add(BundledTdk.extracted());
        this.builtins = new TscriptLibraries(builtinRoots);
    }

    public PackageStore store() {
        return store;
    }

    public PackageRegistry registry() {
        return registry;
    }

    /** Whether packages in {@code packages/} that were not installed by the package manager are replaced. */
    public PackageManager force(boolean force) {
        this.force = force;
        return this;
    }

    /** Whether nothing is downloaded: packages come from the cache (or are installed already). */
    public PackageManager offline(boolean offline) {
        this.offline = offline;
        return this;
    }

    /** Whether packages that are installed already are reported (not before a run). */
    public PackageManager verbose(boolean verbose) {
        this.verbose = verbose;
        return this;
    }

    public PackageCache cache() {
        return cache;
    }

    /** Takes the newest matching versions of all packages, not the installed or locked ones. */
    public PackageManager upgradeAll(boolean upgradeAll) {
        this.upgradeAll = upgradeAll;
        return this;
    }

    /** Takes the newest matching versions of these packages. */
    public PackageManager upgrade(Set<String> names) {
        this.upgrade = Set.copyOf(names);
        return this;
    }

    /** The versions of a project's lock file, or null. */
    public PackageManager lock(LockFile lock) {
        this.lock = lock;
        return this;
    }

    public boolean isBuiltin(String name) {
        return builtins.findModule(name) != null;
    }

    // ------------------------------------------------------------------ requirements

    /**
     * The requirements of a project: its dependencies of the registry, git and urls, and those of
     * its dependencies of paths (they are compiled with the project, their own dependencies are installed).
     * @param projectFile the {@code tscript.toml}
     * @param except names that are left out (they are given on the command line)
     */
    public List<Requirement> requirementsOf(Path projectFile, Set<String> except) throws PackageException {
        List<Requirement> result = new ArrayList<>();
        collect(projectFile, null, except, new HashSet<>(), result);
        return result;
    }

    private void collect(Path toml, String dependencyName, Set<String> except, Set<Path> visited, List<Requirement> result) throws PackageException {
        if (!visited.add(toml.toAbsolutePath().normalize())) return;
        ProjectFile.Manifest manifest;
        try {
            manifest = ProjectFile.readManifest(toml);
        }
        catch (InvalidProjectFileException e) {
            throw new PackageException(e.getMessage(), e);
        }
        String by = dependencyName != null ? dependencyName : manifest.info().name() != null ? manifest.info().name() : toml.toString();
        for (ProjectFile.Dependency dependency : manifest.dependencies().values()) {
            if (dependencyName == null && except.contains(dependency.name())) continue;
            if (dependency.path() != null) {
                Path dependencyToml = dependency.path().resolve(ProjectFile.FILE_NAME);
                if (Files.isRegularFile(dependencyToml)) collect(dependencyToml, dependency.name(), except, visited, result);
                continue;
            }
            result.add(requirement(dependency, by));
        }
    }

    private Requirement requirement(ProjectFile.Dependency dependency, String requiredBy) {
        VersionReq version = dependency.version() == null ? VersionReq.ANY : VersionReq.parse(dependency.version());
        return new Requirement(dependency.name(), version, Source.of(dependency, registry.url()), requiredBy);
    }

    /**
     * The project file of a package of git, a url or this machine (downloaded once per run), e.g. for its name.
     */
    public ProjectFile.Manifest manifestOf(Source source) throws PackageException {
        if (source instanceof Source.Registry) throw new IllegalArgumentException("a package of the registry has a name");
        try {
            return fetch(source, null, null).manifest();
        }
        catch (IOException e) {
            throw new PackageException(e.getMessage() != null ? e.getMessage() : e.toString(), e);
        }
    }

    // ------------------------------------------------------------------ install

    /**
     * Resolves the requirements and installs what is missing.
     * @return the packages of the resolution (with the builtin modules), by name
     */
    public List<Resolved> install(List<Requirement> roots) throws PackageException {
        return install(roots, false);
    }

    /**
     * Resolves the requirements and installs what is missing.
     * @param exact whether the packages of the store that are no longer required are removed (for
     *              the packages of a project, which hold exactly what its tscript.lock says)
     * @return the packages of the resolution (with the builtin modules), by name
     */
    public List<Resolved> install(List<Requirement> roots, boolean exact) throws PackageException {
        try {
            Map<String, Choice> chosen = resolve(roots);
            List<PackageStore.Staged> staged = new ArrayList<>();
            for (Choice choice : chosen.values()) {
                if (choice.kind() != Kind.NEW) continue;
                if (store.hasUnmanaged(choice.name()) && !force) {
                    throw new PackageException(store.root().resolve(choice.name()) + " was not installed by 'tscript install':"
                            + " remove it, or use --force to replace it");
                }
                Fetched f = choice.fetched() != null ? choice.fetched() : fetchRelease(choice.name(), choice.release());
                PackageLayout layout;
                try {
                    layout = PackageLayout.of(f.manifest(), choice.name());
                }
                catch (IllegalArgumentException e) {
                    throw new PackageException("the package '" + choice.name() + "' (" + choice.source().describe() + ") can not be installed: " + e.getMessage());
                }
                staged.add(store.stage(layout, f.manifest().file(), choice.source(), f.sha256(), f.commit(), work()));
            }
            Set<String> rootNames = new HashSet<>();
            for (Requirement r : roots) rootNames.add(r.name());
            for (PackageStore.Staged s : staged) {
                store.commit(s, force);
                String version = s.layout().version() != null ? " " + s.layout().version() : "";
                out.println("installed " + s.layout().name() + version + " from " + s.source().describe());
                if (!s.layout().natives().isEmpty()) {
                    out.println("  note: " + s.layout().name() + " brings native code (Java), which runs with your rights: "
                            + String.join(", ", s.layout().natives()));
                }
            }
            if (exact) {
                for (String name : store.list().keySet()) {
                    Choice c = chosen.get(name);
                    if (c == null || c.kind() == Kind.BUILTIN) {
                        store.uninstall(name);
                        out.println("removed " + name + " (no longer required)");
                    }
                }
            }
            List<Resolved> result = new ArrayList<>();
            for (Choice c : chosen.values()) {
                if (verbose && c.kind() == Kind.INSTALLED && rootNames.contains(c.name())) {
                    out.println(c.name() + (c.version() != null ? " " + c.version() : "") + " is installed already");
                }
                List<String> deps = c.dependencies().stream().map(Requirement::name).distinct().sorted().toList();
                result.add(new Resolved(c.name(), c.version(), c.source(), c.kind() == Kind.BUILTIN, c.kind() == Kind.NEW,
                        c.kind() == Kind.NEW && c.fetched() != null ? c.fetched().sha256() : c.sha256(),
                        c.kind() == Kind.NEW && c.fetched() != null ? c.fetched().commit() : c.commit(), deps));
            }
            result.sort(Comparator.comparing(Resolved::name));
            return result;
        }
        catch (IOException e) {
            throw new PackageException(e.getMessage() != null ? e.getMessage() : e.toString(), e);
        }
        finally {
            close();
        }
    }

    /** Removes the downloads of this run. */
    public void close() {
        if (work != null) {
            try {
                PackageStore.deleteRecursively(work);
            }
            catch (IOException ignored) {
                // left in packages/.tmp
            }
            work = null;
            fetched.clear();
        }
    }

    private Path work() throws IOException {
        if (work == null) work = store.createWorkDirectory();
        return work;
    }

    // ------------------------------------------------------------------ resolution

    private Map<String, Choice> resolve(List<Requirement> roots) throws PackageException, IOException {
        Map<String, Choice> chosen = new TreeMap<>();
        for (int round = 0; ; round++) {
            if (round > 200) throw new PackageException("the dependencies can not be resolved: the choice of versions does not settle");
            Map<String, List<Requirement>> requirements = new TreeMap<>();
            Deque<Requirement> queue = new ArrayDeque<>(roots);
            Set<String> expanded = new HashSet<>();
            while (!queue.isEmpty()) {
                Requirement r = queue.poll();
                requirements.computeIfAbsent(r.name(), k -> new ArrayList<>()).add(r);
                if (expanded.add(r.name())) {
                    Choice c = chosen.get(r.name());
                    if (c != null) queue.addAll(c.dependencies());
                }
            }
            boolean changed = chosen.keySet().retainAll(requirements.keySet());
            for (Map.Entry<String, List<Requirement>> e : requirements.entrySet()) {
                String name = e.getKey();
                Source source = source(name, e.getValue());
                Choice c = chosen.get(name);
                if (c == null || !c.source().key().equals(source.key())
                        || c.kind() != Kind.BUILTIN && !satisfies(c.version(), c.sha256(), e.getValue())) {
                    chosen.put(name, choose(name, source, e.getValue()));
                    changed = true;
                }
            }
            if (!changed) return chosen;
        }
    }

    /** The one source of all requirements of a package. */
    private static Source source(String name, List<Requirement> requirements) throws PackageException {
        Source source = requirements.get(0).source();
        for (Requirement r : requirements) {
            if (!r.source().key().equals(source.key())) {
                throw new PackageException("'" + name + "' is required from two sources: " + source.describe() + " (by "
                        + requirements.get(0).requiredBy() + ") and " + r.source().describe() + " (by " + r.requiredBy() + ")");
            }
        }
        return source;
    }

    private static boolean satisfies(String version, String sha256, List<Requirement> requirements) {
        Version v = Version.tryParse(version);
        for (Requirement r : requirements) {
            if (!r.version().isAny() && (v == null || !r.version().matches(v))) return false;
            if (r.source() instanceof Source.Url url && url.sha256() != null && !url.sha256().equals(sha256)) return false;
        }
        return true;
    }

    private static String describe(List<Requirement> requirements) {
        StringJoiner joiner = new StringJoiner(", ");
        for (Requirement r : requirements) joiner.add((r.version().isAny() ? "any version" : r.version()) + " (by " + r.requiredBy() + ")");
        return joiner.toString();
    }

    private Choice choose(String name, Source source, List<Requirement> requirements) throws PackageException, IOException {
        if (isBuiltin(name)) {
            if (source instanceof Source.Registry) return new Choice(name, source, Kind.BUILTIN, null, List.of(), null, null, null, null);
            throw new PackageException("'" + name + "' is a builtin module: it can not be installed from " + source.describe());
        }
        boolean up = upgradeAll || upgrade.contains(name);
        LockFile.Locked locked = lock != null && !up ? lock.packages().get(name) : null;
        if (locked != null && !locked.source().equals(source.key())) locked = null;
        PackageStore.Installed installed = store.get(name);
        if (installed != null && (installed.source() == null || installed.manifest() == null || !installed.source().key().equals(source.key()))) installed = null;

        return switch (source) {
            case Source.Registry r -> chooseFromRegistry(name, r, requirements, up, locked, installed);
            case Source.Git git -> {
                String lockedCommit = locked != null ? locked.commit() : null;
                if (!up && installed != null && satisfies(installed.version(), null, requirements)
                        && (lockedCommit == null || lockedCommit.equals(installed.commit()))) {
                    yield installedChoice(installed, source);
                }
                Fetched f = fetch(git, lockedCommit, null);
                yield fetchedChoice(name, source, requirements, f);
            }
            case Source.Url url -> {
                String expected = expectedSha(requirements);
                if (expected == null && locked != null) expected = locked.sha256();
                if (!up && installed != null && satisfies(installed.version(), installed.sha256(), requirements)
                        && (expected == null || expected.equals(installed.sha256()))) {
                    yield installedChoice(installed, source);
                }
                Fetched f = fetch(url, null, expected);
                if (expected != null && !expected.equals(f.sha256())) {
                    throw new PackageException("the archive " + url.url() + " has the SHA-256 " + f.sha256() + ", but " + expected
                            + " is expected" + (expectedSha(requirements) == null ? " (by " + LockFile.FILE_NAME + ")" : ""));
                }
                yield fetchedChoice(name, source, requirements, f);
            }
            case Source.Local local -> fetchedChoice(name, source, requirements, fetch(local, null, null));
        };
    }

    private static String expectedSha(List<Requirement> requirements) {
        for (Requirement r : requirements) {
            if (r.source() instanceof Source.Url url && url.sha256() != null) return url.sha256();
        }
        return null;
    }

    private Choice chooseFromRegistry(String name, Source.Registry source, List<Requirement> requirements, boolean up,
                                      LockFile.Locked locked, PackageStore.Installed installed) throws PackageException, IOException {
        // installed in a matching version (and the locked one): no download, not even of the registry
        if (!up && installed != null && satisfies(installed.version(), null, requirements)
                && (locked == null || locked.version().equals(installed.version()))) {
            return installedChoice(installed, source);
        }
        // the locked version is in the cache: no download, not even of the registry
        if (!up && locked != null && locked.sha256() != null && satisfies(locked.version(), null, requirements)) {
            Path cached = cache.archive(locked.sha256());
            if (cached != null) {
                Fetched f = new Fetched(cached, manifest(cached, source), locked.sha256(), null);
                if (name.equals(f.manifest().info().name()) && locked.version().equals(String.valueOf(Version.tryParse(f.manifest().info().version())))) {
                    return new Choice(name, source, Kind.NEW, locked.version(), dependenciesOf(name, f.manifest(), source),
                            locked.sha256(), null, null, f);
                }
            }
        }
        if (offline) {
            throw new PackageException("offline: " + name + (locked != null ? " " + locked.version() : "")
                    + " is neither installed nor in the cache, and the registry can not be read");
        }
        PackageRegistry registryOfSource = source.url().equals(registry.url()) ? registry : new PackageRegistry(source.url());
        PackageRegistry.Entry entry = registryOfSource.entry(name, work());
        if (entry == null) {
            throw new PackageException("there is no package '" + name + "' in " + source.describe() + " (required by "
                    + requirements.stream().map(Requirement::requiredBy).distinct().reduce((a, b) -> a + ", " + b).orElse("") + ")");
        }
        List<PackageRegistry.Release> candidates = new ArrayList<>();
        for (PackageRegistry.Release release : entry.versions().values()) {
            if (satisfies(release.version().toString(), null, requirements)) candidates.add(release);
        }
        PackageRegistry.Release pick = null;
        if (locked != null) pick = find(candidates, locked.version());
        if (pick == null && !up && installed != null) pick = find(candidates, installed.version());
        if (pick == null) pick = candidates.stream().filter(r -> !r.yanked()).findFirst().orElse(null);
        if (pick == null) {
            List<String> available = new ArrayList<>();
            for (PackageRegistry.Release r : entry.versions().descendingMap().values()) available.add(r.version() + (r.yanked() ? " (yanked)" : ""));
            throw new PackageException("no version of '" + name + "' matches " + describe(requirements) + "; "
                    + source.describe() + " has " + (available.isEmpty() ? "none" : String.join(", ", available)));
        }
        if (locked != null && pick.version().toString().equals(locked.version()) && locked.sha256() != null && !locked.sha256().equals(pick.sha256())) {
            throw new PackageException("the archive of " + name + " " + pick.version() + " in " + source.describe()
                    + " is not the one of " + LockFile.FILE_NAME + " (its SHA-256 changed)");
        }
        List<Requirement> dependencies = new ArrayList<>();
        for (Map.Entry<String, String> d : pick.dependencies().entrySet()) {
            dependencies.add(new Requirement(d.getKey(), VersionReq.parse(d.getValue()), source, name));
        }
        boolean isInstalled = installed != null && pick.version().toString().equals(installed.version()) && pick.sha256().equals(installed.sha256());
        return new Choice(name, source, isInstalled ? Kind.INSTALLED : Kind.NEW, pick.version().toString(), dependencies,
                pick.sha256(), null, pick, null);
    }

    private static PackageRegistry.Release find(List<PackageRegistry.Release> candidates, String version) {
        for (PackageRegistry.Release r : candidates) {
            if (r.version().toString().equals(version)) return r;
        }
        return null;
    }

    private Choice installedChoice(PackageStore.Installed installed, Source source) throws PackageException {
        return new Choice(installed.name(), source, Kind.INSTALLED, installed.version(),
                dependenciesOf(installed.name(), installed.manifest(), source), installed.sha256(), installed.commit(), null, null);
    }

    private Choice fetchedChoice(String name, Source source, List<Requirement> requirements, Fetched f) throws PackageException {
        String packageName = f.manifest().info().name();
        if (packageName == null) throw new PackageException(f.manifest().file() + " (" + source.describe() + "): a package needs a name ([package] name = \"...\")");
        if (!packageName.equals(name)) throw new PackageException(source.describe() + " is the package '" + packageName + "', not '" + name + "'");
        String version = f.manifest().info().version();
        for (Requirement r : requirements) {
            if (r.version().isAny()) continue;
            Version v = Version.tryParse(version);
            if (v == null || !r.version().matches(v)) {
                throw new PackageException(name + " of " + source.describe() + " is " + (version == null ? "without a version" : "version " + version)
                        + ", but " + r.requiredBy() + " needs " + r.version());
            }
        }
        return new Choice(name, source, Kind.NEW, version, dependenciesOf(name, f.manifest(), source), f.sha256(), f.commit(), null, f);
    }

    /** The requirements of an installed or downloaded package: they must not be paths. */
    private List<Requirement> dependenciesOf(String name, ProjectFile.Manifest manifest, Source source) throws PackageException {
        List<Requirement> result = new ArrayList<>();
        for (ProjectFile.Dependency d : manifest.dependencies().values()) {
            if (d.path() != null) {
                throw new PackageException("the package '" + name + "' (" + source.describe() + ") has a dependency of a path ('" + d.name()
                        + "'): installed packages can only depend on packages of the registry, of git and of urls");
            }
            Requirement r = requirement(d, name);
            if (source instanceof Source.Registry && !(r.source() instanceof Source.Registry)) {
                throw new PackageException("the package '" + name + "' of the registry depends on " + r.source().describe()
                        + ": packages of the registry can only depend on packages of the registry");
            }
            result.add(r);
        }
        return result;
    }

    // ------------------------------------------------------------------ downloads

    /**
     * Gets a package of git, a url or this machine: from the cache, else downloaded (into the cache).
     * @param rev the commit of a git repository (of tscript.lock), or null
     * @param expectedSha the hash of an archive of a url (of tscript.toml or tscript.lock), or null
     */
    private Fetched fetch(Source source, String rev, String expectedSha) throws PackageException, IOException {
        String key = source.key() + (rev != null ? "@" + rev : "");
        Fetched cached = fetched.get(key);
        if (cached != null) return cached;
        Path project;
        String sha256 = null, commit = null;
        switch (source) {
            case Source.Url url -> {
                project = cache.archive(expectedSha);
                if (project != null) {
                    sha256 = expectedSha;
                }
                else {
                    checkOnline(url.url());
                    out.println("downloading " + url.url());
                    Path archive = Files.createTempDirectory(work(), "fetch").resolve("archive.zip");
                    Downloads.download(url.url(), archive);
                    sha256 = Downloads.sha256(archive);
                    project = cache.putArchive(archive, sha256);
                }
            }
            case Source.Git git -> {
                String knownCommit = rev != null ? rev : git.rev();
                project = cache.git(git.url(), knownCommit);
                if (project != null) {
                    commit = knownCommit;
                }
                else {
                    checkOnline(git.describe());
                    out.println("getting " + git.describe() + (rev != null && git.rev() == null ? " at " + rev : ""));
                    Path directory = Files.createTempDirectory(work(), "fetch");
                    GitFetcher.Checkout checkout = GitFetcher.fetch(git, rev, directory.resolve("repository"));
                    commit = checkout.commit();
                    project = commit != null && commit.matches("[0-9a-f]{40}")
                            ? cache.putGit(git.url(), commit, checkout.directory()) : checkout.directory();
                }
            }
            case Source.Local local -> {
                Path path = local.path();
                if (Files.isDirectory(path)) {
                    project = path;
                }
                else if (Files.isRegularFile(path)) {
                    sha256 = Downloads.sha256(path);
                    project = Downloads.unzip(path, Files.createTempDirectory(work(), "fetch").resolve("package"));
                }
                else {
                    throw new PackageException(path + " does not exist");
                }
            }
            case Source.Registry r -> throw new IllegalArgumentException("fetchRelease");
        }
        Fetched f = new Fetched(project, manifest(project, source), sha256, commit);
        fetched.put(key, f);
        return f;
    }

    private void checkOnline(String what) throws PackageException {
        if (offline) throw new PackageException("offline: " + what + " is not in the cache");
    }

    /** Gets a version of the registry: from the cache, else downloaded (into the cache). */
    private Fetched fetchRelease(String name, PackageRegistry.Release release) throws PackageException, IOException {
        String key = "release+" + name + "@" + release.version();
        Fetched cached = fetched.get(key);
        if (cached != null) return cached;
        Path project = cache.archive(release.sha256());
        if (project == null) {
            checkOnline(name + " " + release.version());
            out.println("downloading " + name + " " + release.version());
            Path archive = Files.createTempDirectory(work(), "fetch").resolve("archive.zip");
            Downloads.download(release.url(), archive);
            String sha256 = Downloads.sha256(archive);
            if (!sha256.equals(release.sha256())) {
                throw new PackageException("the archive of " + name + " " + release.version() + " (" + release.url()
                        + ") does not match its SHA-256 in the registry: it was changed after it was published");
            }
            project = cache.putArchive(archive, sha256);
        }
        ProjectFile.Manifest manifest = manifest(project, new Source.Url(release.url(), release.sha256()));
        if (!name.equals(manifest.info().name()) || !release.version().toString().equals(String.valueOf(Version.tryParse(manifest.info().version())))) {
            throw new PackageException("the archive of " + name + " " + release.version() + " is the package '" + manifest.info().name()
                    + "' version " + manifest.info().version());
        }
        Fetched f = new Fetched(project, manifest, release.sha256(), null);
        fetched.put(key, f);
        return f;
    }

    private static ProjectFile.Manifest manifest(Path project, Source source) throws PackageException {
        try {
            return ProjectFile.readManifest(project.resolve(ProjectFile.FILE_NAME));
        }
        catch (InvalidProjectFileException e) {
            throw new PackageException("the package of " + source.describe() + ": " + e.getMessage(), e);
        }
    }

    /** Fetches and checks a package of a registry, for {@link RegistryCheck}: its layout or a problem. */
    PackageLayout checkRelease(String name, PackageRegistry.Release release) throws PackageException, IOException {
        Fetched f = fetchRelease(name, release);
        try {
            PackageLayout layout = PackageLayout.of(f.manifest(), name);
            for (ProjectFile.Dependency d : f.manifest().dependencies().values()) {
                if (!d.isFromIndex()) {
                    throw new PackageException("its dependency '" + d.name() + "' is not of the registry (a path, git or a url)");
                }
            }
            Map<String, String> declared = new TreeMap<>();
            for (ProjectFile.Dependency d : f.manifest().dependencies().values()) declared.put(d.name(), d.version() != null ? d.version() : "*");
            if (!declared.equals(new TreeMap<>(release.dependencies()))) {
                throw new PackageException("the dependencies of its tscript.toml " + declared + " are not the ones of the registry " + new TreeMap<>(release.dependencies()));
            }
            if (layout.natives().isEmpty() == release.natives()) {
                throw new PackageException("'natives' must be " + !layout.natives().isEmpty() + (layout.natives().isEmpty() ? "" : " (" + String.join(", ", layout.natives()) + ")"));
            }
            return layout;
        }
        catch (IllegalArgumentException e) {
            throw new PackageException(e.getMessage(), e);
        }
    }

    /** Fetches an archive of a url, for {@code tscript registry add}: its manifest, layout and hash. */
    record Archive(ProjectFile.Manifest manifest, PackageLayout layout, String sha256) {
    }

    Archive archive(String url) throws PackageException, IOException {
        Fetched f = fetch(new Source.Url(url, null), null, null);
        try {
            return new Archive(f.manifest(), PackageLayout.of(f.manifest(), null), f.sha256());
        }
        catch (IllegalArgumentException e) {
            throw new PackageException(e.getMessage(), e);
        }
    }
}
