package com.tscript.intellij.types;

import com.intellij.psi.PsiElement;
import com.tscript.intellij.psi.TscriptClassDeclaration;
import com.tscript.intellij.psi.TscriptTypeDeclaration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * A type of the IDE's type analysis: {@link #ANY} (unknown, every type) or a union of classes
 * (builtin types of the prelude like Integer and Null, classes and enums of programs).
 */
public final class TscriptType {

    /** Every type: unknown, or the type hint 'Any'. */
    public static final TscriptType ANY = new TscriptType(null);

    /** The alternatives of the union, null for {@link #ANY}. */
    private final @Nullable Set<TscriptTypeDeclaration> alternatives;

    private TscriptType(@Nullable Set<TscriptTypeDeclaration> alternatives) {
        this.alternatives = alternatives;
    }

    public static @NotNull TscriptType of(@Nullable TscriptTypeDeclaration type) {
        return type == null ? ANY : new TscriptType(Set.of(type));
    }

    /** The union of the types; a union containing Any is Any. */
    public static @NotNull TscriptType union(@NotNull Collection<TscriptType> types) {
        if (types.isEmpty()) return ANY;
        Set<TscriptTypeDeclaration> all = new LinkedHashSet<>();
        for (TscriptType type : types) {
            if (type.isAny()) return ANY;
            all.addAll(type.alternatives);
        }
        return new TscriptType(Collections.unmodifiableSet(all));
    }

    public static @NotNull TscriptType union(@NotNull TscriptType a, @NotNull TscriptType b) {
        return union(List.of(a, b));
    }

    public boolean isAny() {
        return alternatives == null;
    }

    public @NotNull Set<TscriptTypeDeclaration> getAlternatives() {
        return alternatives == null ? Set.of() : alternatives;
    }

    /** The class if the type is exactly one class, otherwise null. */
    public @Nullable TscriptTypeDeclaration single() {
        return alternatives != null && alternatives.size() == 1 ? alternatives.iterator().next() : null;
    }

    public boolean contains(@Nullable PsiElement type) {
        return alternatives != null && alternatives.contains(type);
    }

    /** The union without the alternatives matching the given ones (e.g. without Null). */
    public @NotNull TscriptType without(@NotNull TscriptTypeDeclaration removed) {
        if (alternatives == null) return this;
        Set<TscriptTypeDeclaration> rest = new LinkedHashSet<>(alternatives);
        rest.remove(removed);
        return rest.isEmpty() ? this : new TscriptType(Collections.unmodifiableSet(rest));
    }

    /**
     * Whether a value of this type can be used where the expected type is required: every
     * alternative is the expected type, a subclass of it or, as for Python's float, an Integer
     * where a Real is expected. Any is compatible with everything.
     */
    public boolean isAssignableTo(@NotNull TscriptType expected) {
        if (isAny() || expected.isAny()) return true;
        for (TscriptTypeDeclaration actual : alternatives) {
            if (!isAssignable(actual, expected)) return false;
        }
        return true;
    }

    /** The alternatives of this type that can not be used where the expected type is required. */
    public @NotNull List<TscriptTypeDeclaration> incompatibleAlternatives(@NotNull TscriptType expected) {
        if (isAny() || expected.isAny()) return List.of();
        List<TscriptTypeDeclaration> result = new ArrayList<>();
        for (TscriptTypeDeclaration actual : alternatives) {
            if (!isAssignable(actual, expected)) result.add(actual);
        }
        return result;
    }

    private static boolean isAssignable(TscriptTypeDeclaration actual, TscriptType expected) {
        for (TscriptTypeDeclaration target : expected.getAlternatives()) {
            if (isSubtype(actual, target)) return true;
            if ("Integer".equals(actual.getName()) && "Real".equals(target.getName())
                    && TscriptTypeInference.isBuiltin(actual) && TscriptTypeInference.isBuiltin(target)) return true;
        }
        return false;
    }

    public static boolean isSubtype(@NotNull TscriptTypeDeclaration sub, @NotNull TscriptTypeDeclaration sup) {
        Set<TscriptTypeDeclaration> visited = new HashSet<>();
        for (TscriptTypeDeclaration current = sub; current != null && visited.add(current); ) {
            if (current.equals(sup)) return true;
            current = current instanceof TscriptClassDeclaration cls ? cls.getSuperClass() : null;
        }
        return false;
    }

    /** The type as written in Tscript: {@code Integer | Null}, {@code Any}. */
    public @NotNull String getPresentableText() {
        if (alternatives == null) return "Any";
        StringJoiner joiner = new StringJoiner(" | ");
        for (TscriptTypeDeclaration alternative : alternatives) joiner.add(String.valueOf(alternative.getName()));
        return joiner.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TscriptType other && Objects.equals(alternatives, other.alternatives);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(alternatives);
    }

    @Override
    public String toString() {
        return getPresentableText();
    }
}
