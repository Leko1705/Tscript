package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class NativeCurrentThread extends NativeFunction {

    @Override
    public String getName() {
        return "currentThread";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        // the std.Thread object of the thread, so that x == Thread.currentThread() holds in the
        // thread x; threads without one (the main thread) are represented by the native thread
        TObject wrapper = env.getCurrentThread().getWrapper();
        return wrapper != null ? wrapper : env.getCurrentThread();
    }
}
