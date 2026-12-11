package com.tscript.intellij.types;

import com.tscript.intellij.psi.TscriptTypeDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * What the flow analysis knows about a variable at one point of a function: the values it may
 * have are the value the parameter had when the function was called (passed through type checks,
 * see {@link #entryFilters()}) and/or values of the assigned types (see {@link #isAny()} and
 * {@link #types()}).
 */
public final class TscriptFlowValue {

    /** A parameter at the start of its function: the value passed by the caller. */
    static final TscriptFlowValue ENTRY = new TscriptFlowValue(Set.of(), false, Set.of());

    /** Anything (an assignment of unknown type). */
    static final TscriptFlowValue ANY = new TscriptFlowValue(null, true, Set.of());

    private final @Nullable Set<TscriptTypeFilter> entryFilters;
    private final boolean any;
    private final Set<TscriptTypeDeclaration> types;

    private TscriptFlowValue(@Nullable Set<TscriptTypeFilter> entryFilters, boolean any, Set<TscriptTypeDeclaration> types) {
        this.entryFilters = entryFilters;
        this.any = any;
        this.types = any ? Set.of() : types;
    }

    /** A value of the given type (assigned). */
    static @NotNull TscriptFlowValue of(@NotNull TscriptType type) {
        return type.isAny() ? ANY : new TscriptFlowValue(null, false, type.getAlternatives());
    }

    /**
     * The type checks the value passed by the caller went through to get here, or null if the
     * variable can only hold assigned values here.
     */
    public @Nullable Set<TscriptTypeFilter> entryFilters() {
        return entryFilters;
    }

    boolean isAny() {
        return any;
    }

    Set<TscriptTypeDeclaration> types() {
        return types;
    }

    /** The value on either of two paths. */
    @NotNull TscriptFlowValue join(@NotNull TscriptFlowValue other) {
        Set<TscriptTypeFilter> entry;
        if (entryFilters == null) entry = other.entryFilters;
        else if (other.entryFilters == null) entry = entryFilters;
        else {
            entry = new LinkedHashSet<>(entryFilters);
            entry.retainAll(other.entryFilters);
        }
        boolean joinedAny = any || other.any;
        Set<TscriptTypeDeclaration> joined = Set.of();
        if (!joinedAny) {
            joined = new LinkedHashSet<>(types);
            joined.addAll(other.types);
        }
        return new TscriptFlowValue(entry, joinedAny, joined);
    }

    /** The value after it passed the type check. */
    @NotNull TscriptFlowValue narrow(@NotNull TscriptTypeFilter filter) {
        Set<TscriptTypeFilter> entry = null;
        if (entryFilters != null) {
            entry = new LinkedHashSet<>(entryFilters);
            entry.add(filter);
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
        if (entryFilters != null) {
            if (entryType.isAny()) {
                TscriptTypeFilter positive = entryFilters.stream().filter(TscriptTypeFilter::positive).findFirst().orElse(null);
                if (positive == null) return TscriptType.ANY;
                // Any narrowed by a positive check is its type, the other checks apply to that
                List<TscriptTypeFilter> rest = new ArrayList<>(entryFilters);
                rest.remove(positive);
                result.addAll(TscriptTypeFilter.applyAll(Set.of(positive.type()), rest));
            }
            else {
                result.addAll(TscriptTypeFilter.applyAll(entryType.getAlternatives(), entryFilters));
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
                && Objects.equals(entryFilters, other.entryFilters) && types.equals(other.types);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entryFilters, any, types);
    }

    @Override
    public String toString() {
        return (entryFilters == null ? "" : "entry" + entryFilters + " ") + (any ? "Any" : types.toString());
    }
}
