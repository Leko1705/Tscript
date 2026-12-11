package com.tscript.intellij.types;

import com.tscript.intellij.psi.TscriptTypeDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * What the flow analysis knows about a variable at one point of a function: the values it may
 * have are the value the parameter had when the function was called (passed through type checks,
 * see {@link #entryPaths()}) and/or values of the assigned types (see {@link #isAny()} and
 * {@link #types()}).
 */
public final class TscriptFlowValue {

    /**
     * How many different ways through the type checks are told apart (e.g. the two sides of
     * {@code Type(x) == A or Type(x) == B}); more are merged into the checks they all share.
     */
    private static final int MAX_PATHS = 8;

    /** A parameter at the start of its function: the value passed by the caller. */
    static final TscriptFlowValue ENTRY = new TscriptFlowValue(Set.of(Set.of()), false, Set.of());

    /** Anything (an assignment of unknown type). */
    static final TscriptFlowValue ANY = new TscriptFlowValue(null, true, Set.of());

    private final @Nullable Set<Set<TscriptTypeFilter>> entryPaths;
    private final boolean any;
    private final Set<TscriptTypeDeclaration> types;

    private TscriptFlowValue(@Nullable Set<Set<TscriptTypeFilter>> entryPaths, boolean any, Set<TscriptTypeDeclaration> types) {
        this.entryPaths = entryPaths;
        this.any = any;
        this.types = any ? Set.of() : types;
    }

    /** A value of the given type (assigned). */
    static @NotNull TscriptFlowValue of(@NotNull TscriptType type) {
        return type.isAny() ? ANY : new TscriptFlowValue(null, false, type.getAlternatives());
    }

    /**
     * The ways the value passed by the caller can get here: on each, it went through all of the
     * type checks of the set (it gets here if it passes all checks of one of them). Null if the
     * variable can only hold assigned values here.
     */
    public @Nullable Set<Set<TscriptTypeFilter>> entryPaths() {
        return entryPaths;
    }

    /** The alternatives a passed value of the given type has when it gets here (empty: it never does). */
    public static @NotNull Set<TscriptTypeDeclaration> arriving(@NotNull TscriptTypeDeclaration passed,
                                                                 @NotNull Set<Set<TscriptTypeFilter>> paths) {
        Set<TscriptTypeDeclaration> result = new LinkedHashSet<>();
        for (Set<TscriptTypeFilter> path : paths) result.addAll(TscriptTypeFilter.applyAll(Set.of(passed), path));
        return result;
    }

    boolean isAny() {
        return any;
    }

    Set<TscriptTypeDeclaration> types() {
        return types;
    }

    /** The value on either of two paths. */
    @NotNull TscriptFlowValue join(@NotNull TscriptFlowValue other) {
        Set<Set<TscriptTypeFilter>> entry;
        if (entryPaths == null) entry = other.entryPaths;
        else if (other.entryPaths == null) entry = entryPaths;
        else {
            Set<Set<TscriptTypeFilter>> all = new LinkedHashSet<>(entryPaths);
            all.addAll(other.entryPaths);
            entry = simplify(all);
        }
        boolean joinedAny = any || other.any;
        Set<TscriptTypeDeclaration> joined = Set.of();
        if (!joinedAny) {
            joined = new LinkedHashSet<>(types);
            joined.addAll(other.types);
        }
        return new TscriptFlowValue(entry, joinedAny, joined);
    }

    /**
     * Drops paths with all checks of another path (that one lets through at least the same
     * values) and merges too many paths into the checks common to all of them.
     */
    private static Set<Set<TscriptTypeFilter>> simplify(Set<Set<TscriptTypeFilter>> paths) {
        Set<Set<TscriptTypeFilter>> result = new LinkedHashSet<>();
        for (Set<TscriptTypeFilter> path : paths) {
            boolean covered = false;
            for (Set<TscriptTypeFilter> other : paths) {
                // 'other' has a part of the checks of 'path': it lets through everything 'path' does
                if (other.size() < path.size() && path.containsAll(other)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) result.add(path);
        }
        if (result.size() <= MAX_PATHS) return result;
        Set<TscriptTypeFilter> common = null;
        for (Set<TscriptTypeFilter> path : result) {
            if (common == null) common = new LinkedHashSet<>(path);
            else common.retainAll(path);
        }
        return Set.of(common == null ? Set.of() : common);
    }

    /** The value after it passed the type check. */
    @NotNull TscriptFlowValue narrow(@NotNull TscriptTypeFilter filter) {
        Set<Set<TscriptTypeFilter>> entry = null;
        if (entryPaths != null) {
            entry = new LinkedHashSet<>();
            for (Set<TscriptTypeFilter> path : entryPaths) {
                Set<TscriptTypeFilter> narrowed = new LinkedHashSet<>(path);
                narrowed.add(filter);
                entry.add(narrowed);
            }
        }
        if (any) {
            // Any passing 'is T' is a T; Any passing 'is not T' is still Any
            if (filter.positive()) return new TscriptFlowValue(entry, false, Set.of(filter.type()));
            return new TscriptFlowValue(entry, true, Set.of());
        }
        return new TscriptFlowValue(entry, false, TscriptTypeFilter.applyAll(types, List.of(filter)));
    }

    /**
     * The type of the value, given the type of the value passed by the caller. No possible
     * alternative at all (contradicting checks) is Any, so that nothing is reported.
     */
    @NotNull TscriptType toType(@NotNull TscriptType entryType) {
        if (any) return TscriptType.ANY;
        Set<TscriptTypeDeclaration> result = new LinkedHashSet<>(types);
        if (entryPaths != null) {
            for (Set<TscriptTypeFilter> path : entryPaths) {
                if (entryType.isAny()) {
                    TscriptTypeFilter positive = path.stream().filter(TscriptTypeFilter::positive).findFirst().orElse(null);
                    if (positive == null) return TscriptType.ANY;
                    // Any narrowed by a positive check is its type, the other checks apply to that
                    List<TscriptTypeFilter> rest = new ArrayList<>(path);
                    rest.remove(positive);
                    result.addAll(TscriptTypeFilter.applyAll(Set.of(positive.type()), rest));
                }
                else {
                    result.addAll(TscriptTypeFilter.applyAll(entryType.getAlternatives(), path));
                }
            }
        }
        if (result.isEmpty()) return TscriptType.ANY;
        List<TscriptType> alternatives = new ArrayList<>();
        for (TscriptTypeDeclaration type : result) alternatives.add(TscriptType.of(type));
        return TscriptType.union(alternatives);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TscriptFlowValue other && any == other.any
                && Objects.equals(entryPaths, other.entryPaths) && types.equals(other.types);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entryPaths, any, types);
    }

    @Override
    public String toString() {
        return (entryPaths == null ? "" : "entry" + entryPaths + " ") + (any ? "Any" : types.toString());
    }
}
