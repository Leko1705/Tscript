package com.tscript.pkg;

import com.tscript.library.TscriptLibraries;
import com.tscript.runtime.debugger.remote.Json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * The registry: a git repository with one file per package, {@code index/<name>.json}, read over
 * https. It only points to the archives of the packages (e.g. GitHub releases) and holds their
 * hashes; changes are pull requests that are checked by {@link RegistryCheck}.
 * <pre>
 * {
 *   "name": "colors",
 *   "owners": ["ada"],
 *   "versions": {
 *     "1.2.0": {
 *       "url": "https://github.com/ada/tscript-colors/archive/refs/tags/v1.2.0.zip",
 *       "sha256": "...",
 *       "dependencies": { "strings2": "0.3" },
 *       "natives": false,
 *       "yanked": false
 *     }
 *   }
 * }
 * </pre>
 * The registry of a run is {@value #DEFAULT_URL}, unless the system property
 * {@value #URL_PROPERTY} or the variable {@value #URL_VARIABLE} names another one.
 */
public final class PackageRegistry {

    /** the registry of Tscript: the repository Leko1705/tscript-packages on GitHub */
    public static final String DEFAULT_URL = "https://raw.githubusercontent.com/Leko1705/tscript-packages/main/";
    public static final String URL_PROPERTY = "tscript.registry";
    public static final String URL_VARIABLE = "TSCRIPT_REGISTRY";
    /** the folder of the package files in the registry */
    public static final String INDEX_FOLDER = "index";
    /** Where people browse the packages of the default registry (its files, {@code index/<name>.json}). */
    public static final String BROWSE_URL = "https://github.com/Leko1705/tscript-packages/tree/main/index";

    /**
     * the list of all packages of the registry, {@code {"colors": "1.2.0", ...}} (name to newest version
     * that is not yanked): for completions; written by {@code tscript registry names} after every merge
     */
    public static final String NAMES_FILE = "names.json";

    /**
     * A version of a package.
     * @param dependencies the requirements of its dependencies, all of the registry: name to version requirement
     * @param natives whether it brings natives (Java code)
     * @param yanked whether it is withdrawn: it is installed only when a lock file names it
     */
    public record Release(Version version, String url, String sha256, Map<String, String> dependencies, boolean natives, boolean yanked) {
    }

    /** The file of a package: its owners (GitHub accounts) and its versions, newest first. */
    public record Entry(String name, List<String> owners, NavigableMap<Version, Release> versions) {
    }

    private final String url;
    private final Map<String, Optional<Entry>> cache = new HashMap<>();

    public PackageRegistry(String url) {
        this.url = normalize(url);
    }

    /** The registry of the settings, see {@link PackageRegistry}. */
    public static PackageRegistry fromEnvironment() {
        return new PackageRegistry(configuredUrl());
    }

    public static String configuredUrl() {
        String value = System.getProperty(URL_PROPERTY);
        if (value == null || value.isBlank()) value = System.getenv(URL_VARIABLE);
        return value == null || value.isBlank() ? DEFAULT_URL : normalize(value);
    }

    /** A directory on this machine is a {@code file:} address; every address ends with a '/'. */
    static String normalize(String url) {
        String u = url.strip();
        if (!u.contains("://") && !u.startsWith("file:")) u = Path.of(u).toAbsolutePath().normalize().toUri().toString();
        return u.endsWith("/") ? u : u + "/";
    }

    public String url() {
        return url;
    }

    /**
     * The file of a package.
     * @param work a directory for the download
     * @return the entry or null if the registry has no such package
     * @throws IOException if the registry can not be read or the file is invalid
     */
    public Entry entry(String name, Path work) throws IOException {
        Optional<Entry> cached = cache.get(name);
        if (cached != null) return cached.orElse(null);
        Entry entry;
        try {
            String text = Downloads.text(url + INDEX_FOLDER + "/" + name + ".json", work);
            entry = parse(text, name);
        }
        catch (Downloads.NotFoundException e) {
            entry = null;
        }
        catch (IllegalArgumentException e) {
            throw new IOException("the registry file of '" + name + "' is invalid: " + e.getMessage(), e);
        }
        cache.put(name, Optional.ofNullable(entry));
        return entry;
    }

    /**
     * The names of all packages with their newest versions ({@value #NAMES_FILE}).
     * @param work a directory for the download
     * @return the names, or an empty map if the registry has no list
     */
    public Map<String, String> names(Path work) throws IOException {
        String text;
        try {
            text = Downloads.text(url + NAMES_FILE, work);
        }
        catch (Downloads.NotFoundException e) {
            return Map.of();
        }
        try {
            Map<String, String> result = new TreeMap<>();
            for (Map.Entry<String, Object> e : Json.parseObject(text).entrySet()) {
                if (TscriptLibraries.isIdentifier(e.getKey())) result.put(e.getKey(), e.getValue() instanceof String v ? v : null);
            }
            return result;
        }
        catch (IllegalArgumentException e) {
            throw new IOException(url + NAMES_FILE + " is invalid: " + e.getMessage(), e);
        }
    }

    /** {@value #NAMES_FILE} for the given entries: the newest version of each that is not yanked. */
    public static String namesJson(Collection<Entry> entries) {
        StringBuilder sb = new StringBuilder("{");
        int i = 0;
        for (Entry entry : new TreeMap<>(entries.stream().collect(java.util.stream.Collectors.toMap(Entry::name, e -> e))).values()) {
            String newest = entry.versions().values().stream().filter(r -> !r.yanked()).map(r -> r.version().toString()).findFirst().orElse(null);
            sb.append(i++ == 0 ? "\n  " : ",\n  ").append(Json.write(entry.name())).append(": ").append(Json.write(newest));
        }
        return sb.append(i == 0 ? "}\n" : "\n}\n").toString();
    }

    /**
     * Reads the file of a package.
     * @param expectedName the name of the file, or null
     * @throws IllegalArgumentException if it is invalid
     */
    @SuppressWarnings("unchecked")
    public static Entry parse(String json, String expectedName) {
        Map<String, Object> root = Json.parseObject(json);
        for (String key : root.keySet()) {
            if (!List.of("name", "owners", "versions").contains(key)) throw new IllegalArgumentException("unknown key '" + key + "'");
        }
        if (!(root.get("name") instanceof String name) || !TscriptLibraries.isIdentifier(name)) {
            throw new IllegalArgumentException("'name' must be a package name");
        }
        if (expectedName != null && !name.equals(expectedName)) {
            throw new IllegalArgumentException("'name' is '" + name + "', but the file is " + expectedName + ".json");
        }
        List<String> owners = new ArrayList<>();
        if (!(root.get("owners") instanceof List<?> ownerList) || ownerList.isEmpty()) {
            throw new IllegalArgumentException("'owners' must be a list of GitHub accounts");
        }
        for (Object owner : ownerList) {
            if (!(owner instanceof String s) || s.isBlank()) throw new IllegalArgumentException("'owners' must be a list of GitHub accounts");
            owners.add(s);
        }
        if (!(root.get("versions") instanceof Map<?, ?> versionMap)) throw new IllegalArgumentException("'versions' must be an object");
        NavigableMap<Version, Release> versions = new TreeMap<>(Comparator.reverseOrder());
        for (Map.Entry<?, ?> e : versionMap.entrySet()) {
            String key = (String) e.getKey();
            Version version = Version.tryParse(key);
            if (version == null || !version.toString().equals(key)) {
                throw new IllegalArgumentException("'" + key + "' is no full version (e.g. 1.2.0)");
            }
            if (!(e.getValue() instanceof Map<?, ?> fields)) throw new IllegalArgumentException("version " + key + " must be an object");
            versions.put(version, release(version, (Map<String, Object>) fields));
        }
        return new Entry(name, List.copyOf(owners), Collections.unmodifiableNavigableMap(versions));
    }

    private static Release release(Version version, Map<String, Object> fields) {
        String where = "version " + version + ": ";
        for (String key : fields.keySet()) {
            if (!List.of("url", "sha256", "dependencies", "natives", "yanked").contains(key)) {
                throw new IllegalArgumentException(where + "unknown key '" + key + "'");
            }
        }
        if (!(fields.get("url") instanceof String url) || !(url.startsWith("https://") || url.startsWith("file:"))) {
            throw new IllegalArgumentException(where + "'url' must be the https:// address of a zip archive");
        }
        if (!(fields.get("sha256") instanceof String sha) || !sha.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(where + "'sha256' must be 64 lower case hexadecimal digits");
        }
        Map<String, String> dependencies = new LinkedHashMap<>();
        Object deps = fields.get("dependencies");
        if (deps != null) {
            if (!(deps instanceof Map<?, ?> map)) throw new IllegalArgumentException(where + "'dependencies' must be an object");
            for (Map.Entry<?, ?> d : map.entrySet()) {
                String name = (String) d.getKey();
                if (!TscriptLibraries.isIdentifier(name)) throw new IllegalArgumentException(where + "'" + name + "' is no package name");
                if (!(d.getValue() instanceof String requirement)) {
                    throw new IllegalArgumentException(where + "the dependency '" + name + "' must be a version requirement");
                }
                VersionReq.parse(requirement);
                dependencies.put(name, requirement);
            }
        }
        Object natives = fields.getOrDefault("natives", false), yanked = fields.getOrDefault("yanked", false);
        if (!(natives instanceof Boolean n) || !(yanked instanceof Boolean y)) {
            throw new IllegalArgumentException(where + "'natives' and 'yanked' must be true or false");
        }
        return new Release(version, url, sha, Collections.unmodifiableMap(dependencies), n, y);
    }

    /** The file of a package, formatted for the registry (oldest version first). */
    public static String toJson(Entry entry) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"name\": ").append(Json.write(entry.name())).append(",\n");
        sb.append("  \"owners\": ").append(Json.write(entry.owners())).append(",\n");
        sb.append("  \"versions\": {");
        List<Release> releases = new ArrayList<>(entry.versions().values());
        Collections.reverse(releases);
        for (int i = 0; i < releases.size(); i++) {
            Release r = releases.get(i);
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    ").append(Json.write(r.version().toString())).append(": {\n");
            sb.append("      \"url\": ").append(Json.write(r.url())).append(",\n");
            sb.append("      \"sha256\": ").append(Json.write(r.sha256())).append(",\n");
            sb.append("      \"dependencies\": {");
            int j = 0;
            for (Map.Entry<String, String> d : r.dependencies().entrySet()) {
                sb.append(j++ == 0 ? " " : ", ").append(Json.write(d.getKey())).append(": ").append(Json.write(d.getValue()));
            }
            sb.append(j > 0 ? " }" : "}").append(",\n");
            sb.append("      \"natives\": ").append(r.natives());
            if (r.yanked()) sb.append(",\n      \"yanked\": true");
            sb.append("\n    }");
        }
        sb.append(releases.isEmpty() ? "}\n" : "\n  }\n").append("}\n");
        return sb.toString();
    }
}
