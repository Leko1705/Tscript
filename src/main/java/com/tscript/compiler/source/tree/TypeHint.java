package com.tscript.compiler.source.tree;

import com.tscript.compiler.source.utils.Location;

import java.util.List;
import java.util.StringJoiner;

/**
 * An optional type hint of a parameter or of the result of a function:
 * {@code function f(x: Integer | Null): String}. The alternatives are (possibly qualified) type
 * names, e.g. {@code threading.Thread}; {@code Any} stands for every type, a union containing it is
 * {@code Any}.
 * <p>
 * Type hints are documentation and the source of the type analysis of tools (IDEs); the
 * compiler checks their syntax only, they have no effect on the bytecode.
 *
 * @param location the location of the hint
 * @param alternatives the type names of the union, each a non-empty access chain
 */
public record TypeHint(Location location, List<List<String>> alternatives) {

    public static final String ANY = "Any";

    public TypeHint {
        alternatives = List.copyOf(alternatives);
        for (List<String> alternative : alternatives) {
            if (alternative.size() == 1 && alternative.get(0).equals(ANY)) {
                alternatives = List.of(List.of(ANY));
                break;
            }
        }
    }

    /** Whether the hint allows every type. */
    public boolean isAny() {
        return alternatives.size() == 1 && alternatives.get(0).equals(List.of(ANY));
    }

    @Override
    public String toString() {
        StringJoiner union = new StringJoiner(" | ");
        for (List<String> alternative : alternatives)
            union.add(String.join(".", alternative));
        return union.toString();
    }
}
