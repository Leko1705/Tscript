package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

import static com.tscript.runtime.tni.natfuncs.lib.LibFunction.*;

/**
 * The builtin namespace {@code math}, as in the reference implementation. All functions
 * return Reals, except abs and sign (an Integer for an Integer argument) and min and max
 * (the smaller or larger argument itself).
 */
public final class MathLib {

    private MathLib() {
    }

    public static Type create() {
        TypeBuilder builder = Type.newBuilder("math").setAbstract(true);
        builder.addMember(member("math.pi", (env, args) -> real(Math.PI)));
        builder.addMember(member("math.e", (env, args) -> real(Math.E)));
        builder.addMember(member("math.abs", (env, args) -> {
            if (args.get(0) instanceof TInteger i) return new TInteger(Math.abs(i.getValue()));
            if (args.get(0) instanceof TReal r) return real(Math.abs(r.getValue()));
            return error(env, "math.abs", "x", args.get(0));
        }));
        unary(builder, "sqrt", Math::sqrt);
        unary(builder, "cbrt", Math::cbrt);
        unary(builder, "floor", Math::floor);
        // as JavaScript: .5 is rounded up
        unary(builder, "round", x -> Double.isFinite(x) ? Math.floor(x + 0.5) : x);
        unary(builder, "ceil", Math::ceil);
        unary(builder, "sin", Math::sin);
        unary(builder, "cos", Math::cos);
        unary(builder, "tan", Math::tan);
        unary(builder, "sinh", Math::sinh);
        unary(builder, "cosh", Math::cosh);
        unary(builder, "tanh", Math::tanh);
        unary(builder, "asin", Math::asin);
        unary(builder, "acos", Math::acos);
        unary(builder, "atan", Math::atan);
        builder.addMember(member("math.atan2", (env, args) -> {
            if (!requireNumbers(env, "math.atan2", args, "y", "x")) return null;
            return real(Math.atan2(number(args.get(0)), number(args.get(1))));
        }));
        unary(builder, "asinh", x -> Double.isInfinite(x) ? x : Math.log(x + Math.sqrt(x * x + 1)));
        unary(builder, "acosh", x -> Math.log(x + Math.sqrt(x * x - 1)));
        unary(builder, "atanh", x -> 0.5 * Math.log((1 + x) / (1 - x)));
        unary(builder, "exp", Math::exp);
        unary(builder, "log", Math::log);
        unary(builder, "log2", x -> Math.log(x) / Math.log(2));
        unary(builder, "log10", Math::log10);
        builder.addMember(member("math.pow", (env, args) -> {
            if (!requireNumbers(env, "math.pow", args, "base", "exponent")) return null;
            return real(Math.pow(number(args.get(0)), number(args.get(1))));
        }));
        builder.addMember(member("math.sign", (env, args) -> {
            if (args.get(0) instanceof TInteger i) return new TInteger(Integer.signum(i.getValue()));
            if (args.get(0) instanceof TReal r) return real(Math.signum(r.getValue()));
            return error(env, "math.sign", "x", args.get(0));
        }));
        builder.addMember(member("math.min", (env, args) -> minMax(env, "math.min", args, true)));
        builder.addMember(member("math.max", (env, args) -> minMax(env, "math.max", args, false)));
        builder.addMember(member("math.random", (env, args) -> real(Math.random())));
        return builder.build();
    }

    private static void unary(TypeBuilder builder, String name, DoubleUnaryOperator operation) {
        String qualified = "math." + name;
        builder.addMember(member(qualified, (env, args) -> {
            if (!isNumber(args.get(0))) return error(env, qualified, "x", args.get(0));
            return real(operation.applyAsDouble(number(args.get(0))));
        }));
    }

    private static TObject minMax(Environment env, String function, List<TObject> args, boolean min) {
        TObject a = args.get(0), b = args.get(1);
        Integer order = TNIUtils.order(a, b);
        if (order == null) {
            env.reportRuntimeError(function + ": can not compare " + a.getType().getName() + " and " + b.getType().getName());
            return null;
        }
        if (min) return order <= 0 ? a : b;
        return order >= 0 ? a : b;
    }

    private static TObject error(Environment env, String function, String parameter, TObject got) {
        env.reportRuntimeError(mismatch(function, parameter, "a number (Integer or Real)", got));
        return null;
    }
}
