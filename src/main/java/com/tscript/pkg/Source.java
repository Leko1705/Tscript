package com.tscript.pkg;

import com.tscript.projectfile.ProjectFile;

import java.nio.file.Path;

/**
 * Where a package comes from. Two requirements of the same package must name the same source;
 * {@link #key()} identifies it (in {@code tscript.lock} and in the metadata of installed packages).
 */
public sealed interface Source {

    /** e.g. {@code registry+https://.../}, {@code git+https://github.com/ada/geometry?tag=v1.0} */
    String key();

    /** For messages, e.g. {@code the registry} or {@code git https://github.com/ada/geometry (tag v1.0)}. */
    String describe();

    /** A package of the registry (its index). */
    record Registry(String url) implements Source {
        public String key() {
            return "registry+" + url;
        }

        public String describe() {
            return url.equals(PackageRegistry.DEFAULT_URL) ? "the registry" : "the registry " + url;
        }
    }

    /** A git repository: at a tag, a commit (rev), a branch or its default branch (all null). */
    record Git(String url, String tag, String rev, String branch) implements Source {
        public String key() {
            return "git+" + url + (tag != null ? "?tag=" + tag : rev != null ? "?rev=" + rev : branch != null ? "?branch=" + branch : "");
        }

        public String describe() {
            return "git " + url + (tag != null ? " (tag " + tag + ")" : rev != null ? " (commit " + rev + ")" : branch != null ? " (branch " + branch + ")" : "");
        }
    }

    /** A zip archive, optionally with its expected SHA-256. */
    record Url(String url, String sha256) implements Source {
        public String key() {
            return "url+" + url;
        }

        public String describe() {
            return url;
        }
    }

    /** A project directory or a zip archive on this machine ({@code tscript install ./mylib}). */
    record Local(Path path) implements Source {
        public String key() {
            return "path+" + path;
        }

        public String describe() {
            return path.toString();
        }
    }

    /**
     * The source of a dependency of a project file.
     * @param registry the registry of dependencies without a source
     * @return the source, or null for a dependency of a path (it is compiled with the project)
     */
    static Source of(ProjectFile.Dependency dependency, String registry) {
        if (dependency.path() != null) return null;
        if (dependency.git() != null) return new Git(dependency.git(), dependency.tag(), dependency.rev(), dependency.branch());
        if (dependency.url() != null) return new Url(dependency.url(), dependency.sha256());
        return new Registry(registry);
    }

    /**
     * The source of a {@link #key()}.
     * @return the source or null if the key is none
     */
    static Source parse(String key) {
        if (key == null) return null;
        if (key.startsWith("registry+")) return new Registry(key.substring("registry+".length()));
        if (key.startsWith("url+")) return new Url(key.substring("url+".length()), null);
        if (key.startsWith("path+")) return new Local(Path.of(key.substring("path+".length())));
        if (key.startsWith("git+")) {
            String rest = key.substring("git+".length());
            int q = rest.lastIndexOf('?');
            if (q < 0) return new Git(rest, null, null, null);
            String url = rest.substring(0, q), ref = rest.substring(q + 1);
            int eq = ref.indexOf('=');
            if (eq < 0) return null;
            String value = ref.substring(eq + 1);
            return switch (ref.substring(0, eq)) {
                case "tag" -> new Git(url, value, null, null);
                case "rev" -> new Git(url, null, value, null);
                case "branch" -> new Git(url, null, null, value);
                default -> null;
            };
        }
        return null;
    }
}
