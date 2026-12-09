package com.tscript.runtime.debugger;

import java.util.Objects;

/**
 * A line breakpoint. Its location is either the name of a module ({@code main},
 * {@code util.math}) or the path of the module's source file. Two breakpoints are equal if
 * they have the same location and line, whatever their condition.
 */
public final class BreakPoint {

    public static BreakPoint of(String location, int lineNumber) {
        return of(location, lineNumber, null);
    }

    /**
     * @param condition a Tscript expression evaluated in the scope of the line: the
     *                  program only stops if it is {@code true} (or can not be evaluated).
     *                  {@code null} or blank for an unconditional breakpoint
     */
    public static BreakPoint of(String location, int lineNumber, String condition) {
        if (location == null) {
            throw new NullPointerException("location is null");
        }
        if (lineNumber < 0) {
            throw new IllegalArgumentException("lineNumber is negative");
        }
        return new BreakPoint(location, lineNumber, condition == null || condition.isBlank() ? null : condition);
    }

    /** the module name or source file path */
    public final String location;
    public final int line;
    /** the condition, {@code null} if there is none */
    public final String condition;

    private BreakPoint(String location, int line, String condition) {
        this.location = location;
        this.line = line;
        this.condition = condition;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        BreakPoint that = (BreakPoint) o;
        return line == that.line && Objects.equals(location, that.location);
    }

    @Override
    public int hashCode() {
        return Objects.hash(location, line);
    }

    @Override
    public String toString() {
        return location + ":" + line + (condition == null ? "" : " if " + condition);
    }
}
