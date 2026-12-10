package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.typing.Null;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.Function;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class ThreadSpawnNative extends NativeFunction {

    @Override
    public String getName() {
        return "Thread_spawn_native";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TThread thread = env.getCurrentThread()
                .getVM()
                .spawnThread((Function)arguments.get(0), List.of());
        if (arguments.get(1) == TBoolean.TRUE)
            thread.setDaemon(true);
        // the std.Thread object, returned by Thread.currentThread() in the new thread
        if (arguments.size() > 2 && arguments.get(2) != Null.INSTANCE)
            thread.setWrapper(arguments.get(2));
        return thread;
    }
}
