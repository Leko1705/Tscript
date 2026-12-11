package com.tscript.compiler.source.utils;

/**
 * A position in the source.
 *
 * @param file the file the position is in if it is not the compiled file itself (an included
 *             file), else null
 */
public record Location(int startPos, int endPos, int line, String file) {

    public static Location emptyLocation(){
        return new Location(0, 0, 0);
    }

    private static int checkNonNegative(String spec, int i) {
        if (i < 0)
            throw new IllegalArgumentException(spec + " is < 0");
        return i;
    }

    public Location {
        checkNonNegative("startPos", startPos);
        checkNonNegative("endPos", endPos);
        checkNonNegative("line", line);
    }

    public Location(int startPos, int endPos, int line) {
        this(startPos, endPos, line, null);
    }

    public static Location combine(Location l1, Location l2){
        int s = Math.min(l1.startPos, l2.startPos);
        int e = Math.max(l1.endPos, l2.endPos);
        int l = Math.min(l1.line, l2.line);
        return new Location(s, e, l, l1.file != null ? l1.file : l2.file);
    }

}
