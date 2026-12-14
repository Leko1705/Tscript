package com.tscript.pkg;

import com.tscript.projectfile.ProjectFile;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * The tools of the registry repository: {@link #check} is run by its workflow on every pull request
 * ({@code tscript registry check}), {@link #add} writes the entry of a new version for a pull
 * request ({@code tscript registry add}).
 */
public final class RegistryCheck {

    private RegistryCheck() {
    }

    /**
     * Checks the index of a pull request against the one of its base:
     * <ul>
     *     <li>every file is valid, named after its package, and the package is no builtin module</li>
     *     <li>no file is deleted, and the versions of the base are unchanged (only {@code yanked} may change)</li>
     *     <li>only owners change a package; the author of a new package is one of its owners</li>
     *     <li>a new name is not the name of another package in other letter case or without '_'</li>
     *     <li>the dependencies are packages of the registry (or builtin modules) with a matching version</li>
     *     <li>the archive of every new version matches its hash, is the package and version, has the
     *     dependencies and natives of the entry, and keeps its modules in {@code src/<name>/}</li>
     * </ul>
     * @param base the registry before the pull request (a directory with {@code index/}), or null for a full check without history
     * @param head the registry of the pull request
     * @param author the GitHub account of the pull request, or null to skip the checks of owners
     * @return the problems (empty if the pull request may be merged)
     */
    public static List<String> check(Path base, Path head, String author, PackageManager manager, PrintStream out) throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, String> baseFiles = base != null ? files(base) : Map.of();
        Map<String, String> headFiles = files(head);
        Map<String, PackageRegistry.Entry> headEntries = new TreeMap<>();
        for (Map.Entry<String, String> file : headFiles.entrySet()) {
            try {
                headEntries.put(file.getKey(), PackageRegistry.parse(file.getValue(), file.getKey()));
            }
            catch (IllegalArgumentException e) {
                problems.add("index/" + file.getKey() + ".json: " + e.getMessage());
            }
        }
        for (String name : baseFiles.keySet()) {
            if (!headFiles.containsKey(name)) problems.add("index/" + name + ".json was deleted: yank its versions instead (\"yanked\": true)");
        }
        Map<String, String> normalized = new HashMap<>();
        for (String name : baseFiles.keySet()) normalized.put(normalize(name), name);

        for (PackageRegistry.Entry entry : headEntries.values()) {
            String name = entry.name(), where = "index/" + name + ".json: ";
            if (manager.isBuiltin(name)) problems.add(where + "'" + name + "' is a builtin module");
            for (PackageRegistry.Release release : entry.versions().values()) {
                for (Map.Entry<String, String> d : release.dependencies().entrySet()) {
                    String problem = dependencyProblem(d.getKey(), d.getValue(), headEntries, manager);
                    if (problem != null) problems.add(where + "version " + release.version() + ": " + problem);
                }
            }
            String baseText = baseFiles.get(name);
            if (base != null && headFiles.get(name).equals(baseText)) continue; // unchanged

            PackageRegistry.Entry old = null;
            if (baseText != null) {
                try {
                    old = PackageRegistry.parse(baseText, name);
                }
                catch (IllegalArgumentException e) {
                    old = null; // the base is broken: check it as a new package
                }
            }
            if (old == null) {
                String similar = normalized.get(normalize(name));
                if (similar != null && !similar.equals(name)) problems.add(where + "the name is too close to the package '" + similar + "'");
                if (author != null && !entry.owners().contains(author)) {
                    problems.add(where + "the owners of a new package must include the author of the pull request (" + author + ")");
                }
            }
            else {
                if (author != null && !old.owners().contains(author)) {
                    problems.add(where + "only its owners (" + String.join(", ", old.owners()) + ") can change it, not " + author);
                }
                for (PackageRegistry.Release published : old.versions().values()) {
                    PackageRegistry.Release now = entry.versions().get(published.version());
                    if (now == null) {
                        problems.add(where + "version " + published.version() + " was removed: yank it instead (\"yanked\": true)");
                    }
                    else if (!now.url().equals(published.url()) || !now.sha256().equals(published.sha256())
                            || !now.dependencies().equals(published.dependencies()) || now.natives() != published.natives()) {
                        problems.add(where + "version " + published.version() + " was changed: a published version can only be yanked");
                    }
                }
            }
            for (PackageRegistry.Release release : entry.versions().values()) {
                if (old != null && old.versions().containsKey(release.version())) continue;
                out.println("checking " + name + " " + release.version() + " (" + release.url() + ")");
                try {
                    manager.checkRelease(name, release);
                }
                catch (PackageException | IOException e) {
                    problems.add(where + "version " + release.version() + ": " + e.getMessage());
                }
            }
        }
        return problems;
    }

    private static String dependencyProblem(String name, String requirement, Map<String, PackageRegistry.Entry> entries, PackageManager manager) {
        PackageRegistry.Entry dependency = entries.get(name);
        if (dependency == null) return manager.isBuiltin(name) ? null : "the dependency '" + name + "' is no package of the registry";
        VersionReq req = VersionReq.parse(requirement);
        for (PackageRegistry.Release r : dependency.versions().values()) {
            if (!r.yanked() && req.matches(r.version())) return null;
        }
        return "no version of the dependency '" + name + "' matches " + requirement;
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replace("_", "");
    }

    /** The files {@code index/<name>.json} of a registry, by name. */
    private static Map<String, String> files(Path registry) throws IOException {
        Map<String, String> result = new TreeMap<>();
        Path index = registry.resolve(PackageRegistry.INDEX_FOLDER);
        if (!Files.isDirectory(index)) return result;
        try (Stream<Path> files = Files.list(index)) {
            for (Path file : files.sorted().toList()) {
                String fileName = file.getFileName().toString();
                if (fileName.endsWith(".json")) result.put(fileName.substring(0, fileName.length() - 5), Files.readString(file));
            }
        }
        return result;
    }

    /**
     * Writes {@value PackageRegistry#NAMES_FILE} of a registry: the names of all its packages with
     * their newest versions (run by the workflow of the registry after every merge).
     * @return the file
     */
    public static Path writeNames(Path registry) throws IOException, PackageException {
        List<PackageRegistry.Entry> entries = new ArrayList<>();
        for (Map.Entry<String, String> file : files(registry).entrySet()) {
            try {
                entries.add(PackageRegistry.parse(file.getValue(), file.getKey()));
            }
            catch (IllegalArgumentException e) {
                throw new PackageException("index/" + file.getKey() + ".json: " + e.getMessage());
            }
        }
        Path names = registry.resolve(PackageRegistry.NAMES_FILE);
        Files.writeString(names, PackageRegistry.namesJson(entries));
        return names;
    }

    /**
     * Adds a version to the registry: downloads the zip archive of a package (e.g. of a GitHub
     * release), checks it and writes its entry into {@code index/<name>.json}.
     * @param owner the GitHub account of a new package, or null for a package that is in the registry
     * @return the file that was written
     */
    public static Path add(Path registry, String url, String owner, PackageManager manager) throws PackageException, IOException {
        PackageManager.Archive archive = manager.archive(url);
        ProjectFile.Manifest manifest = archive.manifest();
        String name = archive.layout().name();
        Version version = archive.layout().version();
        if (version == null) throw new PackageException(manifest.file().getFileName() + ": a package of the registry needs a version ([package] version = \"1.0.0\")");
        Map<String, String> dependencies = new LinkedHashMap<>();
        for (ProjectFile.Dependency d : manifest.dependencies().values()) {
            if (!d.isFromIndex()) {
                throw new PackageException("the dependency '" + d.name() + "' is a path, git or a url: a package of the registry can only depend on packages of the registry");
            }
            dependencies.put(d.name(), d.version() != null ? d.version() : "*");
        }
        Path file = registry.resolve(PackageRegistry.INDEX_FOLDER).resolve(name + ".json");
        PackageRegistry.Entry entry;
        if (Files.isRegularFile(file)) {
            try {
                entry = PackageRegistry.parse(Files.readString(file), name);
            }
            catch (IllegalArgumentException e) {
                throw new PackageException(file + " is invalid: " + e.getMessage());
            }
            if (entry.versions().containsKey(version)) throw new PackageException(name + " " + version + " is in the registry already: publish a new version");
        }
        else {
            if (owner == null) throw new PackageException("'" + name + "' is a new package: give its owner (--owner <GitHub account>)");
            entry = new PackageRegistry.Entry(name, List.of(owner), new TreeMap<>(Comparator.reverseOrder()));
        }
        NavigableMap<Version, PackageRegistry.Release> versions = new TreeMap<>(Comparator.reverseOrder());
        versions.putAll(entry.versions());
        versions.put(version, new PackageRegistry.Release(version, url, archive.sha256(), dependencies, !archive.layout().natives().isEmpty(), false));
        Files.createDirectories(file.getParent());
        Files.writeString(file, PackageRegistry.toJson(new PackageRegistry.Entry(name, entry.owners(), versions)));
        return file;
    }
}
