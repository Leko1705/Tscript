package com.tscript.pkg;

import java.util.Objects;

/**
 * A version of a package, as in semantic versioning: {@code major.minor.patch}, optionally with
 * a pre-release ({@code 1.2.0-beta.1}); build metadata ({@code +build}) is ignored. Missing parts
 * are 0, so {@code 1.2} is {@code 1.2.0}.
 */
public record Version(int major, int minor, int patch, String preRelease) implements Comparable<Version> {

    public Version {
        if (major < 0 || minor < 0 || patch < 0) throw new IllegalArgumentException("negative version");
        if (preRelease != null && preRelease.isEmpty()) preRelease = null;
    }

    public Version(int major, int minor, int patch) {
        this(major, minor, patch, null);
    }

    /**
     * @param text e.g. {@code 1.2.3}, {@code 1.2} or {@code 1.2.3-beta.1}
     * @throws IllegalArgumentException if it is no version
     */
    public static Version parse(String text) {
        Version version = tryParse(text);
        if (version == null) throw new IllegalArgumentException("'" + text + "' is no version (e.g. 1.2.0)");
        return version;
    }

    /** The version, or null if the text is none. */
    public static Version tryParse(String text) {
        if (text == null) return null;
        String s = text.strip();
        if (s.startsWith("v")) s = s.substring(1);
        int plus = s.indexOf('+');
        if (plus >= 0) s = s.substring(0, plus);
        String pre = null;
        int dash = s.indexOf('-');
        if (dash >= 0) {
            pre = s.substring(dash + 1);
            s = s.substring(0, dash);
            if (pre.isEmpty() || !pre.matches("[0-9A-Za-z.-]+")) return null;
        }
        String[] parts = s.split("\\.", -1);
        if (parts.length < 1 || parts.length > 3) return null;
        int[] numbers = new int[3];
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].matches("[0-9]{1,9}")) return null;
            numbers[i] = Integer.parseInt(parts[i]);
        }
        return new Version(numbers[0], numbers[1], numbers[2], pre);
    }

    public boolean isPreRelease() {
        return preRelease != null;
    }

    /** The same version without its pre-release. */
    Version release() {
        return preRelease == null ? this : new Version(major, minor, patch);
    }

    @Override
    public int compareTo(Version other) {
        int c = Integer.compare(major, other.major);
        if (c != 0) return c;
        c = Integer.compare(minor, other.minor);
        if (c != 0) return c;
        c = Integer.compare(patch, other.patch);
        if (c != 0) return c;
        if (Objects.equals(preRelease, other.preRelease)) return 0;
        if (preRelease == null) return 1; // a release is newer than its pre-releases
        if (other.preRelease == null) return -1;
        String[] a = preRelease.split("\\."), b = other.preRelease.split("\\.");
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            boolean an = a[i].matches("[0-9]+"), bn = b[i].matches("[0-9]+");
            if (an && bn) c = Long.compare(Long.parseLong(a[i]), Long.parseLong(b[i]));
            else if (an) c = -1;
            else if (bn) c = 1;
            else c = a[i].compareTo(b[i]);
            if (c != 0) return c;
        }
        return Integer.compare(a.length, b.length);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch + (preRelease != null ? "-" + preRelease : "");
    }
}
