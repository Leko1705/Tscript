package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.view.GraphicsContext;
import com.tscript.runtime.view.Turtle;

import static com.tscript.runtime.tni.natfuncs.lib.LibFunction.*;

/** The builtin namespace {@code turtle} of the reference implementation. */
public final class TurtleLib {

    private TurtleLib() {
    }

    private static Turtle turtle(Environment env) {
        return GraphicsContext.of(env.getCurrentThread().getVM()).turtle();
    }

    public static Type create() {
        TypeBuilder b = Type.newBuilder("turtle").setAbstract(true);
        b.addMember(member("turtle.reset", (env, args) -> {
            if (!requireNumbers(env, "turtle.reset", args, "x", "y", "degrees")) return null;
            if (!(args.get(3) instanceof TBoolean down)) {
                env.reportRuntimeError(mismatch("turtle.reset", "down", "a Boolean", args.get(3)));
                return null;
            }
            turtle(env).reset(number(args.get(0)), number(args.get(1)), number(args.get(2)), down.getValue());
            return Null.INSTANCE;
        }));
        b.addMember(member("turtle.move", (env, args) -> {
            if (!requireNumbers(env, "turtle.move", args, "distance")) return null;
            turtle(env).move(number(args.get(0)));
            return Null.INSTANCE;
        }));
        b.addMember(member("turtle.turn", (env, args) -> {
            if (!requireNumbers(env, "turtle.turn", args, "degrees")) return null;
            turtle(env).turn(number(args.get(0)));
            return Null.INSTANCE;
        }));
        b.addMember(member("turtle.color", (env, args) -> {
            if (!requireNumbers(env, "turtle.color", args, "red", "green", "blue")) return null;
            turtle(env).color(number(args.get(0)), number(args.get(1)), number(args.get(2)));
            return Null.INSTANCE;
        }));
        b.addMember(member("turtle.pen", (env, args) -> {
            if (!(args.get(0) instanceof TBoolean down)) {
                env.reportRuntimeError(mismatch("turtle.pen", "down", "a Boolean", args.get(0)));
                return null;
            }
            turtle(env).pen(down.getValue());
            return Null.INSTANCE;
        }));
        return b.build();
    }
}
