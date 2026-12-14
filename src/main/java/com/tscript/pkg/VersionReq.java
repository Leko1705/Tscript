package com.tscript.pkg;

import java.util.ArrayList;
import java.util.List;

/**
 * A version requirement of a dependency, as in Cargo: comparators separated by commas, all of
 * which must match.
 * <pre>
 * "1.2"      ^1.2    caret (the default): &gt;=1.2.0, &lt;2.0.0   ("0.3" is &gt;=0.3.0, &lt;0.4.0)
 * "~1.2"     tilde: &gt;=1.2.0, &lt;1.3.0
 * "=1.2.3"   exactly 1.2.3
 * "&gt;=1.2, &lt;1.5"  ranges
 * "1.*"      wildcard: &gt;=1.0.0, &lt;2.0.0
 * "*"        any version
 * </pre>
 * Pre-releases ({@code 1.3.0-beta}) only match a comparator that names a pre-release of the same
 * {@code major.minor.patch}, so that a requirement does not pick up pre-releases by accident.
 */
public final class VersionReq {

    /** One comparator as a range: {@code lower <= v < upper} (each bound may be inclusive or exclusive, or absent). */
    private record Range(Version lower, boolean lowerInclusive, Version upper, boolean upperInclusive, Version preReleaseOf) {

        boolean matches(Version v) {
            if (lower != null) {
                int c = v.compareTo(lower);
                if (c < 0 || (c == 0 && !lowerInclusive)) return false;
            }
            if (upper != null) {
                int c = v.compareTo(upper);
                if (c > 0 || (c == 0 && !upperInclusive)) return false;
            }
            return true;
        }
    }

    public static final VersionReq ANY = new VersionReq("*", List.of());

    private final String text;
    private final List<Range> ranges;

    private VersionReq(String text, List<Range> ranges) {
        this.text = text;
        this.ranges = ranges;
    }

    /**
     * @throws IllegalArgumentException if the text is no requirement
     */
    public static VersionReq parse(String text) {
        String s = text.strip();
        if (s.isEmpty()) throw new IllegalArgumentException("the version requirement is empty (\"*\" for any)");
        if (s.equals("*")) return new VersionReq("*", List.of());
        List<Range> ranges = new ArrayList<>();
        for (String part : s.split(",", -1)) {
            String comparator = part.strip();
            if (comparator.isEmpty()) throw new IllegalArgumentException("'" + text + "' has an empty comparator");
            ranges.add(comparator(comparator, text));
        }
        return new VersionReq(s, List.copyOf(ranges));
    }

    /** The requirement {@code major.minor} of a version, as {@code tscript install} saves it: compatible updates are allowed. */
    public static String caretOf(Version version) {
        if (version.major() == 0 && version.minor() == 0) return "0.0." + version.patch();
        return version.major() + "." + version.minor();
    }

    private static Range comparator(String s, String text) {
        String op;
        if (s.startsWith(">=") || s.startsWith("<=")) op = s.substring(0, 2);
        else if (s.startsWith(">") || s.startsWith("<") || s.startsWith("=") || s.startsWith("^") || s.startsWith("~")) op = s.substring(0, 1);
        else op = "^";
        boolean explicit = !Character.isDigit(s.charAt(0));
        String v = s.substring(op.equals("^") && !s.startsWith("^") ? 0 : op.length()).strip();

        // the parts given: 1, 1.2 or 1.2.3 (1.* and 1.2.* are 1 and 1.2)
        String pre = null;
        int dash = v.indexOf('-');
        if (dash >= 0) {
            pre = v.substring(dash + 1);
            v = v.substring(0, dash);
        }
        String[] parts = v.split("\\.", -1);
        int given = 0;
        int[] n = new int[3];
        boolean wildcard = false;
        for (int i = 0; i < parts.length; i++) {
            if (i >= 3) throw invalid(text);
            if (parts[i].equals("*") || parts[i].equals("x")) {
                wildcard = true;
                if (i != parts.length - 1 || i == 0 || explicit) throw invalid(text);
                break;
            }
            if (!parts[i].matches("[0-9]{1,9}")) throw invalid(text);
            n[i] = Integer.parseInt(parts[i]);
            given++;
        }
        if (given == 0) throw invalid(text);
        if (pre != null && (given < 3 || pre.isEmpty() || !pre.matches("[0-9A-Za-z.-]+"))) throw invalid(text);
        if (wildcard) op = "~";

        Version exact = new Version(n[0], n[1], n[2], pre);
        Version preOf = pre != null ? exact : null;
        // the next version after the given parts, e.g. 1.2 -> 1.3.0
        Version next = given == 1 ? new Version(n[0] + 1, 0, 0) : given == 2 ? new Version(n[0], n[1] + 1, 0) : new Version(n[0], n[1], n[2] + 1);
        return switch (op) {
            case "^" -> {
                Version upper;
                if (n[0] > 0 || given == 1) upper = new Version(n[0] + 1, 0, 0);
                else if (n[1] > 0 || given == 2) upper = new Version(0, n[1] + 1, 0);
                else upper = new Version(0, 0, n[2] + 1);
                yield new Range(exact, true, upper, false, preOf);
            }
            case "~" -> new Range(exact, true, given == 1 ? new Version(n[0] + 1, 0, 0) : new Version(n[0], n[1] + 1, 0), false, preOf);
            case "=" -> given == 3 ? new Range(exact, true, exact, true, preOf) : new Range(exact, true, next, false, preOf);
            case ">=" -> new Range(exact, true, null, false, preOf);
            case ">" -> given == 3 ? new Range(exact, false, null, false, preOf) : new Range(next, true, null, false, preOf);
            case "<" -> new Range(null, false, exact, false, preOf);
            case "<=" -> given == 3 ? new Range(null, false, exact, true, preOf) : new Range(null, false, next, false, preOf);
            default -> throw invalid(text);
        };
    }

    private static IllegalArgumentException invalid(String text) {
        return new IllegalArgumentException("'" + text + "' is no version requirement (e.g. \"1.2\", \"~1.2\", \"=1.2.3\", \">=1.2, <2\" or \"*\")");
    }

    public boolean matches(Version version) {
        for (Range range : ranges) {
            if (!range.matches(version)) return false;
        }
        if (version.isPreRelease()) {
            // only if a comparator names a pre-release of the same major.minor.patch
            Version release = version.release();
            boolean named = false;
            for (Range range : ranges) {
                if (range.preReleaseOf() != null && range.preReleaseOf().release().equals(release)) named = true;
            }
            return named;
        }
        return true;
    }

    public boolean isAny() {
        return ranges.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof VersionReq other && text.equals(other.text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    @Override
    public String toString() {
        return text;
    }
}
