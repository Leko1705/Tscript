package com.tscript.intellij.types;

import com.tscript.intellij.psi.TscriptTypeDeclaration;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What a type check tells about a value: it is (or is not) of the type. {@code x typeof T} also
 * holds for subclasses of T, {@code Type(x) == T} and {@code x == null} only for exactly T.
 *
 * @param exact    whether only exactly the type matches (not its subclasses)
 * @param positive whether the value is of the type (false: it is not)
 */
public record TscriptTypeFilter(@NotNull TscriptTypeDeclaration type, boolean exact, boolean positive) {

    public @NotNull TscriptTypeFilter negate() {
        return new TscriptTypeFilter(type, exact, !positive);
    }

    /**
     * The alternatives a value of the given alternative (the class or one of its subclasses) can
     * have when it passes the filter.
     */
    public @NotNull Set<TscriptTypeDeclaration> apply(@NotNull TscriptTypeDeclaration alternative) {
        boolean matches = exact ? alternative.equals(type) : TscriptType.isSubtype(alternative, type);
        if (positive) {
            if (matches) return Set.of(alternative);
            // the alternative stands for subclasses too: one of them may be the type
            if (TscriptType.isSubtype(type, alternative)) return Set.of(type);
            return Set.of();
        }
        if (!matches) return Set.of(alternative);
        // 'Type(x) != C' still allows subclasses of C; builtin types have none
        if (exact && !TscriptTypeInference.isBuiltin(alternative)) return Set.of(alternative);
        return Set.of();
    }

    /** The alternatives of the value that pass all filters. */
    public static @NotNull Set<TscriptTypeDeclaration> applyAll(@NotNull Set<TscriptTypeDeclaration> alternatives,
                                                          @NotNull Iterable<TscriptTypeFilter> filters) {
        Set<TscriptTypeDeclaration> current = alternatives;
        for (TscriptTypeFilter filter : filters) {
            Set<TscriptTypeDeclaration> next = new LinkedHashSet<>();
            for (TscriptTypeDeclaration alternative : current) next.addAll(filter.apply(alternative));
            current = next;
        }
        return current;
    }
}
