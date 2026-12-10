package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;
import com.tscript.runtime.typing.*;

import java.util.List;

/**
 * A native function of a builtin namespace or class that is declared in the prelude,
 * e.g. {@code math.sqrt} or {@code canvas.Bitmap.width}, implemented by a lambda.
 */
public final class LibFunction extends NativeFunction {

    /** The implementation: returns the result or null if an error was reported. */
    @FunctionalInterface
    public interface Body {
        TObject evaluate(Environment env, List<TObject> args);
    }

    private final String name;
    private final Body body;

    /**
     * @param qualifiedName the name of the declaration in the prelude, e.g. {@code math.sqrt}
     * @param body the implementation
     */
    public LibFunction(String qualifiedName, Body body) {
        super(Prelude.ref(qualifiedName));
        int dot = qualifiedName.lastIndexOf('.');
        this.name = dot < 0 ? qualifiedName : qualifiedName.substring(dot + 1);
        this.body = body;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        return body.evaluate(env, arguments);
    }

    /** A public, immutable member holding the function. */
    public static Member member(String qualifiedName, Body body) {
        LibFunction function = new LibFunction(qualifiedName, body);
        return Member.of(Visibility.PUBLIC, false, function.getName(), function);
    }

    /* ---------- argument helpers: they report an error and return null on a type mismatch ---------- */

    public static boolean isNumber(TObject o) {
        return o instanceof TInteger || o instanceof TReal;
    }

    public static double number(TObject o) {
        return o instanceof TInteger i ? i.getValue() : ((TReal) o).getValue();
    }

    /** Checks that the argument is numeric, reporting "numeric argument expected" otherwise. */
    public static boolean requireNumbers(Environment env, String function, List<TObject> args, String... names) {
        for (int i = 0; i < names.length; i++) {
            if (!isNumber(args.get(i))) {
                env.reportRuntimeError(mismatch(function, names[i], "a number (Integer or Real)", args.get(i)));
                return false;
            }
        }
        return true;
    }

    public static String mismatch(String function, String parameter, String expected, TObject got) {
        return "argument '" + parameter + "' of " + function + " must be " + expected
                + "; got " + got.getType().getName();
    }

    public static TObject real(double value) {
        return new TReal(value);
    }
}
