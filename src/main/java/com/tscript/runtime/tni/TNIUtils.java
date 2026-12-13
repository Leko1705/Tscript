package com.tscript.runtime.tni;

import com.tscript.runtime.core.NativeFrame;
import com.tscript.runtime.core.VirtualFrame;
import com.tscript.runtime.core.TThread;
import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.typing.*;

import java.util.List;
import java.util.function.Supplier;

public class TNIUtils {

    /**
     * Converts a value to a string as print does: objects with a {@code __str__} method are
     * converted by it (also inside of arrays and dictionaries), arrays are printed as
     * {@code [1,2]} and dictionaries as {@code {a:1,b:2}} (as in the reference implementation).
     * @return the string or null if an error was reported
     */
    public static String toString(Environment env, TObject object) {
        StringBuilder sb = new StringBuilder();
        if (!appendString(env, object, sb, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>())))
            return null;
        return sb.toString();
    }

    private static boolean appendString(Environment env, TObject object, StringBuilder sb, java.util.Set<TObject> containers) {
        if (object instanceof TArray array) {
            if (!containers.add(array)) {
                env.reportRuntimeError(RECURSIVE_DATA_STRUCTURE);
                return false;
            }
            sb.append('[');
            boolean first = true;
            for (TObject item : array.getValue()) {
                if (!first) sb.append(',');
                first = false;
                if (!appendString(env, item, sb, containers)) return false;
            }
            sb.append(']');
            containers.remove(array);
            return true;
        }
        if (object instanceof TDictionary dict) {
            if (!containers.add(dict)) {
                env.reportRuntimeError(RECURSIVE_DATA_STRUCTURE);
                return false;
            }
            sb.append('{');
            boolean first = true;
            for (java.util.Map.Entry<TObject, TObject> entry : dict.getValue().entrySet()) {
                if (!first) sb.append(',');
                first = false;
                if (!appendString(env, entry.getKey(), sb, containers)) return false;
                sb.append(':');
                if (!appendString(env, entry.getValue(), sb, containers)) return false;
            }
            sb.append('}');
            containers.remove(dict);
            return true;
        }
        Member definedFunction = lookupStrMethod(object);
        String s = definedFunction == null
                ? object.getDisplayName()
                : getDefinedPrintable((TThread) env, object, definedFunction);
        if (s == null) return false;
        sb.append(s);
        return true;
    }

    public static final String RECURSIVE_DATA_STRUCTURE = "recursive data structure: the container contains itself";

    private static Member lookupStrMethod(TObject object) {
        Member definedFunction = object.loadMember("__str__");
        if (definedFunction != null) return definedFunction;
        if (object.getSuper() == null) return null;
        return lookupStrMethod(object.getSuper());
    }

    private static String getDefinedPrintable(TThread thread,
                                              TObject object,
                                              Member definedFunction){
        TObject candidate = definedFunction.get();
        if (candidate instanceof Function c && c.getParameters(thread).count() == 0){
            TObject toPrint = thread.call(c, List.of());
            if (toPrint == null) return null;
            if (toPrint == c.getOwner()) {
                thread.reportRuntimeError("internalStackOverflowError in print: unable to print owner recursively");
                return null;
            }
            return toString(thread, toPrint);
        }
        else {
            return object.getDisplayName();
        }
    }


    /**
     * Equality of the == operator, as in the reference implementation: numbers are equal if
     * they have the same value (1 == 1.0, NaN == NaN), arrays and dictionaries if their items
     * are equal, all other values by their own equality (objects by identity).
     */
    public static boolean areEqual(TObject o1, TObject o2) {
        return areEqual(o1, o2, 0);
    }

    private static boolean areEqual(TObject o1, TObject o2, int depth) {
        if (o1 == o2) return true;
        if (isNumber(o1) && isNumber(o2)) {
            double a = toDouble(o1), b = toDouble(o2);
            return a == b || (Double.isNaN(a) && Double.isNaN(b));
        }
        if (depth > MAX_DEPTH) return false; // recursive data structure
        if (o1 instanceof TArray a1 && o2 instanceof TArray a2) {
            List<TObject> l1 = a1.getValue(), l2 = a2.getValue();
            if (l1.size() != l2.size()) return false;
            for (int i = 0; i < l1.size(); i++)
                if (!areEqual(l1.get(i), l2.get(i), depth + 1)) return false;
            return true;
        }
        if (o1 instanceof TDictionary d1 && o2 instanceof TDictionary d2) {
            java.util.Map<TObject, TObject> m1 = d1.getValue(), m2 = d2.getValue();
            if (m1.size() != m2.size()) return false;
            for (java.util.Map.Entry<TObject, TObject> entry : m1.entrySet()) {
                if (!m2.containsKey(entry.getKey())) return false;
                if (!areEqual(entry.getValue(), m2.get(entry.getKey()), depth + 1)) return false;
            }
            return true;
        }
        return o1.equals(o2);
    }

    private static final int MAX_DEPTH = 10_000;

    private static boolean isNumber(TObject o) {
        return o instanceof TInteger || o instanceof TReal;
    }

    private static double toDouble(TObject o) {
        return o instanceof TInteger i ? i.getValue() : ((TReal) o).getValue();
    }

    /**
     * The order of the operators {@code < <= > >=}, as in the reference implementation:
     * numbers by value, strings lexicographically, arrays lexicographically by their items,
     * and null equals null.
     * @return a negative number, zero or a positive number, or null if the values can not be ordered
     */
    public static Integer order(TObject o1, TObject o2) {
        return order(o1, o2, 0);
    }

    private static Integer order(TObject o1, TObject o2, int depth) {
        if (o1 == Null.INSTANCE && o2 == Null.INSTANCE) return 0;
        if (o1 instanceof TInteger i1 && o2 instanceof TInteger i2) return Integer.compare(i1.getValue(), i2.getValue());
        if (isNumber(o1) && isNumber(o2)) {
            double a = toDouble(o1), b = toDouble(o2);
            // as in JavaScript: a comparison with NaN orders it after everything
            return a <= b ? (a < b ? -1 : 0) : 1;
        }
        if (o1 instanceof TString s1 && o2 instanceof TString s2) return Integer.signum(s1.getValue().compareTo(s2.getValue()));
        if (o1 instanceof TArray a1 && o2 instanceof TArray a2) {
            if (depth > MAX_DEPTH) return null;
            List<TObject> l1 = a1.getValue(), l2 = a2.getValue();
            int m = Math.min(l1.size(), l2.size());
            for (int i = 0; i < m; i++) {
                Integer c = order(l1.get(i), l2.get(i), depth + 1);
                if (c == null || c != 0) return c;
            }
            return Integer.compare(l1.size(), l2.size());
        }
        return o1 == o2 && o1 == Null.INSTANCE ? Integer.valueOf(0) : null;
    }

    @JITSensitive
    public static boolean isTrue(TObject object) {
        if (object instanceof TBoolean i && !i.getValue()) return false;
        if (object == Null.INSTANCE) return false;
        if (object instanceof TInteger i && i.getValue() == 0) return false;
        if (object instanceof TString s && s.getValue().isEmpty()) return false;
        return !(object instanceof TArray a) || !a.getValue().isEmpty();
    }

    /**
     * Searches a member of the object, its super objects and, as in the reference implementation,
     * the static members of their classes ({@code a.s} for a static {@code A.s}).
     */
    /**
     * Searches a member like {@link #searchMember(TObject, String)}, skipping members that are
     * less visible than the given visibility, as in the reference implementation: if a subclass
     * declares a private method {@code who} and its superclass a public one, {@code obj.who()}
     * calls the public one.
     * @return the first accessible member, otherwise the first member of the name (to report
     * that it is not accessible), or null if there is none
     */
    public static Member searchMember(TObject object, String name, Visibility minimum) {
        Member first = null;
        boolean instance = !(object instanceof Type);
        while (object != null){
            Member member = object.loadMember(name);
            if (member == null) {
                Type type = instance ? object.getType() : null;
                if (type != null) member = type.loadMember(name);
            }
            if (member != null) {
                if (member.getVisibility().ordinal() <= minimum.ordinal()) return member;
                if (first == null) first = member;
            }
            object = object.getSuper();
        }
        return first;
    }

    public static Member searchMember(TObject object, String name) {
        boolean instance = !(object instanceof Type);
        while (object != null){
            Member member = object.loadMember(name);
            if (member != null)
                return member;
            Type type = instance ? object.getType() : null;
            if (type != null) {
                member = type.loadMember(name);
                if (member != null)
                    return member;
            }
            object = object.getSuper();
        }
        return null;
    }

    public static TObject evalNativeContext(
            TThread thread,
            Callable callable,
            Supplier<TObject> callback
    ) {
        NativeFrame frame = new NativeFrame(callable);
        thread.frameStack.push(frame);
        TObject result = callback.get();
        if (result == null) return null;
        thread.frameStack.pop();
        return result;
    }

}
