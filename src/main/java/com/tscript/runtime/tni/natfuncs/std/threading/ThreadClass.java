package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeClass;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.typing.Function;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import java.util.List;

/**
 * The Java implementation of {@code native class Thread} of the tdk (threading.tscript): its
 * instances are the {@link TThread}s themselves.
 */
public final class ThreadClass extends NativeClass {

    @Override
    public String getName() {
        return "Thread";
    }

    /** {@code native constructor(runnable, daemon)}: creates the (not yet started) thread. */
    @Override
    public NativeObject construct(Environment env, List<TObject> arguments) {
        if (!(arguments.get(0) instanceof Function runnable)) {
            env.reportRuntimeError("Function expected for runnable");
            return null;
        }
        TThread thread = env.getCurrentThread().getVM().spawnThread(runnable, List.of());
        if (arguments.size() > 1 && arguments.get(1) == TBoolean.TRUE)
            thread.setDaemon(true);
        return thread;
    }
}
