package com.tscript.compiler.impl.generation.gen;

public class Context {

    private final CompFile file;
    private int nextFunctionIndex = 0;

    /** How often each name of a lambda was given: a second lambda on a line gets a suffix #2. */
    private final java.util.Map<String, Integer> lambdaNames = new java.util.HashMap<>();

    public Context(CompFile file) {
        this.file = file;
    }

    public int getNextFunctionIndex() {
        return nextFunctionIndex++;
    }

    /**
     * @param prefix the qualified name of the enclosing function (empty on the top level)
     * @param line the line of the lambda
     * @return the name of a lambda, e.g. {@code outer.anonymous:12}, or {@code outer.anonymous:12#2}
     * for the second lambda of that function on the line
     */
    public String lambdaName(String prefix, int line) {
        String name = qualify(prefix, "anonymous:" + line);
        int count = lambdaNames.merge(name, 1, Integer::sum);
        return count == 1 ? name : name + "#" + count;
    }

    /** Joins the name of an enclosing scope (empty on the top level) and a name with a dot. */
    public static String qualify(String prefix, String name) {
        return prefix.isEmpty() ? name : prefix + "." + name;
    }

    public CompFile getFile() {
        return file;
    }
}
