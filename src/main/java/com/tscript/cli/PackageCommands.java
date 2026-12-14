package com.tscript.cli;

import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.*;
import com.tscript.projectfile.ProjectFile;
import picocli.CommandLine;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Callable;

/**
 * The commands of the package manager: {@code tscript install}, {@code uninstall}, {@code list} and
 * {@code registry} (the tools of the registry repository). See {@code hotwo/packages.md}.
 */
final class PackageCommands {

    private PackageCommands() {
    }

    private static Path workingDirectory() {
        return Path.of(System.getProperty("user.dir"));
    }

    private static Path home(PrintStream err) {
        Path home = TscriptLibraries.home();
        if (home == null) err.println("error: no Tscript home: set TSCRIPT_HOME");
        return home;
    }

    /** A package of the command line. @param name null if it is only known from its tscript.toml */
    private record Spec(String argument, String name, VersionReq version, Source source) {
    }

    /**
     * {@code colors}, {@code colors@1.2}, {@code ./mylib}, {@code mylib.zip},
     * {@code https://.../x.zip}, {@code git+https://github.com/ada/geometry@v1.0}
     */
    static Spec parseSpec(String argument, String branch, String sha256, String registry) {
        String a = argument.strip();
        if (a.startsWith("git+") || (a.startsWith("https://") && (a.endsWith(".git") || a.matches(".*\\.git@[^/]+")))) {
            String url = a.startsWith("git+") ? a.substring(4) : a;
            String ref = null;
            int at = url.lastIndexOf('@');
            if (at > url.lastIndexOf('/')) {
                ref = url.substring(at + 1);
                url = url.substring(0, at);
            }
            if (ref != null && branch != null) throw new IllegalArgumentException(argument + ": give a tag or commit (@...) or --branch, not both");
            boolean commit = ref != null && ref.matches("[0-9a-f]{7,40}");
            return new Spec(argument, null, VersionReq.ANY, new Source.Git(url, commit ? null : ref, commit ? ref : null, branch));
        }
        if (branch != null) throw new IllegalArgumentException("--branch is for git repositories (git+https://...)");
        if (a.startsWith("https://") || a.startsWith("file:")) {
            if (sha256 != null && !sha256.matches("[0-9a-fA-F]{64}")) throw new IllegalArgumentException("--sha256 must be 64 hexadecimal digits");
            return new Spec(argument, null, VersionReq.ANY, new Source.Url(a, sha256 == null ? null : sha256.toLowerCase(Locale.ROOT)));
        }
        if (sha256 != null) throw new IllegalArgumentException("--sha256 is for archives of a url (https://...)");
        if (a.startsWith("http://")) throw new IllegalArgumentException(argument + ": only https:// addresses are allowed");
        boolean looksLikePath = a.startsWith(".") || a.startsWith("/") || a.startsWith("~") || a.contains("/") || a.contains("\\")
                || a.endsWith(".zip");
        if (looksLikePath) {
            Path path;
            try {
                String p = a.startsWith("~") ? System.getProperty("user.home") + a.substring(1) : a;
                path = workingDirectory().resolve(p).toAbsolutePath().normalize();
            }
            catch (InvalidPathException e) {
                throw new IllegalArgumentException(argument + " is no valid path");
            }
            if (!Files.exists(path)) throw new IllegalArgumentException(path + " does not exist");
            return new Spec(argument, null, VersionReq.ANY, new Source.Local(path));
        }
        String name = a, version = null;
        int at = a.indexOf('@');
        if (at >= 0) {
            name = a.substring(0, at);
            version = a.substring(at + 1);
        }
        if (!TscriptLibraries.isIdentifier(name)) {
            throw new IllegalArgumentException("'" + argument + "' is no package: give a name (colors, colors@1.2), a path, an https:// archive or git+https://...");
        }
        return new Spec(argument, name, version == null ? VersionReq.ANY : VersionReq.parse(version), new Source.Registry(registry));
    }

    // ------------------------------------------------------------------ syncing a project

    static PackageManager projectManager(Path home, Path projectFile, String registryUrl, PrintStream out) {
        return ProjectPackages.manager(home, projectFile, registryUrl, out);
    }

    static List<PackageManager.Resolved> syncProject(PackageManager manager, Path projectFile, List<PackageManager.Requirement> extra,
                                                    Set<String> except, PrintStream out) throws PackageException, IOException {
        return ProjectPackages.sync(manager, projectFile, extra, except, out);
    }

    /**
     * {@code tscript run}: installs what the project needs before it is run, like {@code uv run}.
     * Nothing is downloaded (not even the registry is read) if the packages of the project match
     * its tscript.toml and tscript.lock.
     * @return 0, or the exit code of a failure (reported)
     */
    static int syncBeforeRun(Path projectFile, boolean offline) {
        Path home = TscriptLibraries.home();
        if (home == null) return 0; // no cache, no packages: tscript.toml reports what is missing
        PackageManager manager = projectManager(home, projectFile, PackageRegistry.configuredUrl(), System.out)
                .offline(offline).verbose(false);
        try {
            syncProject(manager, projectFile, List.of(), Set.of(), System.out);
            return 0;
        }
        catch (PackageException | IOException e) {
            System.err.println("error: " + e.getMessage());
            System.err.println("(the packages of the project could not be installed; 'tscript run --no-sync' runs without installing)");
            return -1;
        }
        finally {
            manager.close();
        }
    }

    private static void writeLock(Path file, List<PackageManager.Resolved> resolved, PrintStream out) throws IOException {
        ProjectPackages.writeLock(file, resolved, out);
    }

    // ------------------------------------------------------------------ install

    @CommandLine.Command(name = "install", mixinStandardHelpOptions = true,
            description = {
                    "installs packages.",
                    "In a project (a " + ProjectFile.FILE_NAME + " here or above): installs exactly the packages it needs into"
                            + " <project>/.tscript/packages and writes " + LockFile.FILE_NAME + "; given packages are added to its"
                            + " [dependencies] first. Downloads are kept in TSCRIPT_HOME/cache for all projects.",
                    "Outside a project, or with -g: installs the given packages into TSCRIPT_HOME/packages, for all projects.",
                    "A package is a name of the registry (colors, colors@1.2), a project directory or zip archive (./mylib),"
                            + " a zip archive of a url (https://.../x.zip) or a git repository (git+https://host/repo[@tag or commit])."})
    static final class Install implements Callable<Integer> {

        @CommandLine.Parameters(arity = "0..*", paramLabel = "package", description = "the packages to install")
        List<String> packages = new ArrayList<>();

        @CommandLine.Option(names = {"-g", "--global"}, description = "installs into TSCRIPT_HOME/packages (for all projects) instead of the project")
        boolean global;

        @CommandLine.Option(names = {"-U", "--upgrade"}, description = "takes the newest matching versions (of the given packages, else of all), not the installed or locked ones")
        boolean upgrade;

        @CommandLine.Option(names = {"--offline"}, description = "downloads nothing: packages come from the cache")
        boolean offline;

        @CommandLine.Option(names = {"--force"}, description = "replaces packages that were not installed by 'tscript install' (copied by hand)")
        boolean force;

        @CommandLine.Option(names = {"--branch"}, paramLabel = "branch", description = "the branch of a git repository")
        String branch;

        @CommandLine.Option(names = {"--sha256"}, paramLabel = "hash", description = "the expected SHA-256 of an archive of a url")
        String sha256;

        @CommandLine.Option(names = {"--registry"}, paramLabel = "url", description = "the registry (default: TSCRIPT_REGISTRY, else " + PackageRegistry.DEFAULT_URL + ")")
        String registry;

        @Override
        public Integer call() {
            PrintStream out = System.out, err = System.err;
            Path home = home(err);
            if (home == null) return 1;
            String registryUrl = registry != null ? new PackageRegistry(registry).url() : PackageRegistry.configuredUrl();
            Path project = global ? null : ProjectFile.find(workingDirectory());
            if (project == null && packages.isEmpty()) {
                err.println(global ? "error: give the packages to install: tscript install -g <package>"
                        : "error: no " + ProjectFile.FILE_NAME + " in this directory or above it: run 'tscript install <package>' (installs for all projects)");
                return 1;
            }
            PackageManager manager = (project != null ? projectManager(home, project, registryUrl, out)
                    : new PackageManager(home, new PackageRegistry(registryUrl), out)).force(force).offline(offline);
            try {
                if (packages.isEmpty()) {
                    manager.upgradeAll(upgrade);
                    List<PackageManager.Requirement> roots = manager.requirementsOf(project, Set.of());
                    syncProject(manager, project, List.of(), Set.of(), out);
                    if (roots.isEmpty()) out.println("the project has no dependencies to install");
                    return 0;
                }

                List<Spec> specs = new ArrayList<>();
                for (String argument : packages) {
                    Spec spec;
                    try {
                        spec = parseSpec(argument, branch, sha256, registryUrl);
                    }
                    catch (IllegalArgumentException e) {
                        err.println("error: " + e.getMessage());
                        return 1;
                    }
                    if (spec.name() == null) {
                        String name = manager.manifestOf(spec.source()).info().name();
                        if (name == null) {
                            err.println("error: " + argument + " has no name ([package] name = \"...\" of its " + ProjectFile.FILE_NAME + ")");
                            return 1;
                        }
                        spec = new Spec(argument, name, spec.version(), spec.source());
                    }
                    specs.add(spec);
                }
                Set<String> names = new LinkedHashSet<>();
                for (Spec spec : specs) names.add(spec.name());
                if (upgrade) manager.upgrade(names);

                if (project == null) {
                    List<PackageManager.Requirement> roots = new ArrayList<>();
                    for (Spec spec : specs) roots.add(new PackageManager.Requirement(spec.name(), spec.version(), spec.source(), "the command line"));
                    manager.install(roots, false);
                    return 0;
                }

                // in a project: install, then add them to its [dependencies]
                List<PackageManager.Requirement> extra = new ArrayList<>();
                String by = project.getParent().getFileName() != null ? project.getParent().getFileName().toString() : ProjectFile.FILE_NAME;
                for (Spec spec : specs) {
                    if (spec.source() instanceof Source.Local local && Files.isDirectory(local.path())) {
                        // a dependency of a path: compiled with the project, its dependencies are installed
                        extra.addAll(manager.requirementsOf(local.path().resolve(ProjectFile.FILE_NAME), Set.of()));
                    }
                    else {
                        extra.add(new PackageManager.Requirement(spec.name(), spec.version(), spec.source(), by));
                    }
                }
                Path lockFile = project.resolveSibling(LockFile.FILE_NAME);
                manager.lock(LockFile.read(lockFile));
                List<PackageManager.Requirement> roots = new ArrayList<>(manager.requirementsOf(project, names));
                roots.addAll(extra);
                List<PackageManager.Resolved> resolved = manager.install(roots, true);
                Map<String, PackageManager.Resolved> byName = new HashMap<>();
                for (PackageManager.Resolved r : resolved) byName.put(r.name(), r);
                for (Spec spec : specs) {
                    String value;
                    if (spec.source() instanceof Source.Registry) {
                        PackageManager.Resolved r = byName.get(spec.name());
                        Version version = r != null ? Version.tryParse(r.version()) : null;
                        String requirement = !spec.version().isAny() ? spec.version().toString()
                                : version != null ? VersionReq.caretOf(version) : "*";
                        value = ProjectEditor.registryValue(requirement);
                    }
                    else {
                        value = ProjectEditor.sourceValue(spec.source(), project.getParent());
                    }
                    ProjectEditor.setDependency(project, spec.name(), value);
                    out.println("added " + spec.name() + " = " + value + " to " + project);
                }
                writeLock(lockFile, resolved, out);
                return 0;
            }
            catch (PackageException | IOException e) {
                err.println("error: " + e.getMessage());
                return 1;
            }
            finally {
                manager.close();
            }
        }
    }

    // ------------------------------------------------------------------ uninstall

    @CommandLine.Command(name = "uninstall", mixinStandardHelpOptions = true,
            description = {"removes packages.",
                    "In a project: removes them from its [dependencies] and from its packages (unless another package needs them),"
                            + " and updates " + LockFile.FILE_NAME + ".",
                    "Outside a project, or with -g: removes them from TSCRIPT_HOME/packages."})
    static final class Uninstall implements Callable<Integer> {

        @CommandLine.Parameters(arity = "1..*", paramLabel = "package", description = "the names of the packages")
        List<String> packages = new ArrayList<>();

        @CommandLine.Option(names = {"-g", "--global"}, description = "removes them from TSCRIPT_HOME/packages instead of the project")
        boolean global;

        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            Path project = global ? null : ProjectFile.find(workingDirectory());
            if (project != null) return uninstallFromProject(home, project);
            PackageStore store = PackageStore.ofHome(home);
            int exitCode = 0;
            for (String name : packages) {
                try {
                    if (store.uninstall(name)) {
                        System.out.println("uninstalled " + name + " from " + store.root());
                        for (PackageStore.Installed other : store.list().values()) {
                            if (other.manifest() != null && other.manifest().dependencies().containsKey(name)) {
                                System.out.println("  note: " + other.name() + " depends on " + name);
                            }
                        }
                    }
                    else if (store.hasUnmanaged(name)) {
                        System.err.println("error: " + name + " was not installed by 'tscript install': remove it from " + store.root() + " by hand");
                        exitCode = 1;
                    }
                    else {
                        System.err.println("error: " + name + " is not installed in " + store.root());
                        exitCode = 1;
                    }
                }
                catch (IOException e) {
                    System.err.println("error: can not uninstall " + name + ": " + e.getMessage());
                    exitCode = 1;
                }
            }
            return exitCode;
        }

        private int uninstallFromProject(Path home, Path project) {
            try {
                for (String name : packages) {
                    if (!ProjectEditor.removeDependency(project, name)) {
                        System.err.println("error: " + name + " is no dependency in [dependencies] of " + project
                                + " (use -g for the packages of all projects)");
                        return 1;
                    }
                    System.out.println("removed " + name + " from " + project);
                }
            }
            catch (IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
            PackageManager manager = projectManager(home, project, PackageRegistry.configuredUrl(), System.out).verbose(false);
            try {
                syncProject(manager, project, List.of(), Set.of(), System.out);
                return 0;
            }
            catch (PackageException | IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
            finally {
                manager.close();
            }
        }
    }

    // ------------------------------------------------------------------ list

    @CommandLine.Command(name = "list", mixinStandardHelpOptions = true,
            description = "lists the installed packages of the project (<project>/.tscript/packages), or of TSCRIPT_HOME/packages"
                    + " (outside a project, or with -g), with their versions and sources")
    static final class ListPackages implements Callable<Integer> {

        @CommandLine.Option(names = {"-g", "--global"}, description = "lists TSCRIPT_HOME/packages")
        boolean global;

        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            Path project = global ? null : ProjectFile.find(workingDirectory());
            PackageStore store = project != null ? PackageStore.ofProject(project.getParent()) : PackageStore.ofHome(home);
            SortedMap<String, PackageStore.Installed> installed = store.list();
            SortedSet<String> unmanaged = store.unmanaged();
            if (installed.isEmpty() && unmanaged.isEmpty()) {
                System.out.println("no packages installed in " + store.root());
                return 0;
            }
            System.out.println(store.root() + ":");
            int width = 4;
            for (String name : installed.keySet()) width = Math.max(width, name.length());
            for (PackageStore.Installed p : installed.values()) {
                String source = p.source() == null ? "" : p.source().describe() + (p.commit() != null && !(p.source() instanceof Source.Git g && g.rev() != null)
                        ? " at " + p.commit().substring(0, Math.min(12, p.commit().length())) : "");
                System.out.printf("  %-" + width + "s  %-10s  %s%n", p.name(), p.version() != null ? p.version() : "-", source);
            }
            if (!unmanaged.isEmpty()) {
                System.out.println("not installed by 'tscript install': " + String.join(", ", unmanaged));
            }
            return 0;
        }
    }

    // ------------------------------------------------------------------ cache

    @CommandLine.Command(name = "cache", mixinStandardHelpOptions = true,
            description = "the downloads of 'tscript install' in TSCRIPT_HOME/cache, shared by all projects: shows where and how large it is",
            subcommands = {CacheClean.class})
    static final class Cache implements Callable<Integer> {
        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            PackageCache cache = PackageCache.ofHome(home);
            try {
                System.out.printf("%s (%.1f MB)%n", cache.root(), cache.size() / 1e6);
                return 0;
            }
            catch (IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
        }
    }

    @CommandLine.Command(name = "clean", mixinStandardHelpOptions = true,
            description = "removes the cache; installed packages are kept, they are downloaded again when needed")
    static final class CacheClean implements Callable<Integer> {
        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            PackageCache cache = PackageCache.ofHome(home);
            try {
                cache.clean();
                System.out.println("removed " + cache.root());
                return 0;
            }
            catch (IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
        }
    }

    // ------------------------------------------------------------------ registry

    @CommandLine.Command(name = "registry", mixinStandardHelpOptions = true,
            description = "the tools of the registry repository (a git repository with index/<name>.json)",
            subcommands = {RegistryAdd.class, RegistryCheckCommand.class, RegistryNames.class})
    static final class Registry implements Callable<Integer> {
        @Override
        public Integer call() {
            new CommandLine(this).usage(System.out);
            return 0;
        }
    }

    @CommandLine.Command(name = "add", mixinStandardHelpOptions = true,
            description = "adds a version of a package to a checkout of the registry, for a pull request: downloads its zip archive"
                    + " (e.g. https://github.com/<you>/<repo>/archive/refs/tags/v1.0.0.zip), checks it and writes index/<name>.json")
    static final class RegistryAdd implements Callable<Integer> {

        @CommandLine.Parameters(index = "0", paramLabel = "url", description = "the https:// address of the zip archive of the version")
        String url;

        @CommandLine.Option(names = {"--registry-dir"}, paramLabel = "directory", description = "the checkout of the registry (default: the working directory)")
        Path directory;

        @CommandLine.Option(names = {"--owner"}, paramLabel = "account", description = "the GitHub account that owns a new package")
        String owner;

        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            Path registry = directory != null ? directory : workingDirectory();
            PackageManager manager = new PackageManager(home, PackageRegistry.fromEnvironment(), System.out);
            try {
                Path file = RegistryCheck.add(registry, url, owner, manager);
                System.out.println("wrote " + file + ": commit it and open a pull request");
                return 0;
            }
            catch (PackageException | IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
            finally {
                manager.close();
            }
        }
    }

    @CommandLine.Command(name = "names", mixinStandardHelpOptions = true,
            description = "writes " + PackageRegistry.NAMES_FILE + " of a checkout of the registry: all packages with their newest"
                    + " versions, for the completions of the IDE (run by the workflow of the registry after every merge)")
    static final class RegistryNames implements Callable<Integer> {

        @CommandLine.Option(names = {"--registry-dir"}, paramLabel = "directory", description = "the checkout of the registry (default: the working directory)")
        Path directory;

        @Override
        public Integer call() {
            try {
                System.out.println("wrote " + RegistryCheck.writeNames(directory != null ? directory : workingDirectory()));
                return 0;
            }
            catch (PackageException | IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
        }
    }

    @CommandLine.Command(name = "check", mixinStandardHelpOptions = true,
            description = "checks the registry of a pull request against its base (run by the workflow of the registry)")
    static final class RegistryCheckCommand implements Callable<Integer> {

        @CommandLine.Option(names = {"--base"}, paramLabel = "directory", description = "the checkout of the base branch (default: no base, all files are new)")
        Path base;

        @CommandLine.Option(names = {"--head"}, paramLabel = "directory", description = "the checkout of the pull request (default: the working directory)")
        Path head;

        @CommandLine.Option(names = {"--author"}, paramLabel = "account", description = "the GitHub account of the pull request (default: owners are not checked)")
        String author;

        @Override
        public Integer call() {
            Path home = home(System.err);
            if (home == null) return 1;
            PackageManager manager = new PackageManager(home, PackageRegistry.fromEnvironment(), System.out);
            try {
                List<String> problems = RegistryCheck.check(base, head != null ? head : workingDirectory(), author, manager, System.out);
                if (problems.isEmpty()) {
                    System.out.println("the registry is fine");
                    return 0;
                }
                for (String problem : problems) System.out.println("problem: " + problem);
                return 1;
            }
            catch (IOException e) {
                System.err.println("error: " + e.getMessage());
                return 1;
            }
            finally {
                manager.close();
            }
        }
    }
}
