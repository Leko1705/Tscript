package com.tscript.runtime.typing;

import java.math.BigInteger;
import java.util.regex.Pattern;

/**
 * The conversions of the constructors Integer(...) and Real(...), as in the reference implementation.
 */
final class NumberConversion {

    private NumberConversion() {
    }

    private static final Pattern DECIMAL = Pattern.compile("(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?");
    private static final Pattern REAL = Pattern.compile("\\d+(\\.\\d+)?([eE][+-]?\\d+)?");

    /**
     * Converts a double to a 32 bit integer as JavaScript's {@code value | 0} does
     * (the value modulo 2^32). The value must be finite.
     */
    static int toInt32(double value) {
        double truncated = value < 0 ? Math.ceil(value) : Math.floor(value);
        if (Math.abs(truncated) < 2147483648.0) return (int) truncated;
        return new java.math.BigDecimal(truncated).toBigInteger().intValue();
    }

    /**
     * Parses the string of Integer(string): an optional sign followed by a number (decimal with
     * fraction and exponent, or 0x, 0b, 0o); the value is rounded down.
     * @return the value or null if the string is no number
     */
    static Double parseIntegerString(String text) {
        String s = text.trim();
        double sign = 1;
        if (s.startsWith("-")) {
            sign = -1;
            s = s.substring(1);
        }
        else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        if (s.isEmpty()) return null;
        String lower = s.toLowerCase();
        try {
            if (lower.startsWith("0x")) return sign * new BigInteger(s.substring(2), 16).doubleValue();
            if (lower.startsWith("0b")) return sign * new BigInteger(s.substring(2), 2).doubleValue();
            if (lower.startsWith("0o")) return sign * new BigInteger(s.substring(2), 8).doubleValue();
        }
        catch (NumberFormatException e) {
            return null;
        }
        if (!DECIMAL.matcher(s).matches()) return null;
        return sign * Double.parseDouble(s);
    }

    /**
     * Parses the string of Real(string): any number of sign characters followed by digits,
     * an optional fraction and an optional exponent.
     * @return the value or null if the string is no number
     */
    static Double parseRealString(String text) {
        String s = text.trim();
        int start = 0;
        double factor = 1;
        while (start < s.length() && (s.charAt(start) == '-' || s.charAt(start) == '+' || s.charAt(start) == ' ')) {
            if (s.charAt(start) == '-') factor = -factor;
            start++;
        }
        s = s.substring(start);
        if (!REAL.matcher(s).matches()) return null;
        return factor * Double.parseDouble(s);
    }
}
