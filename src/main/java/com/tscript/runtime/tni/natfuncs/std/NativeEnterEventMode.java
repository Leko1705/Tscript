package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.view.EventLoop;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class NativeEnterEventMode extends NativeFunction {

    @Override
    public String getName() {
        return "enterEventMode";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        if (env.getCurrentThread() != env.getCurrentThread().getVM().getMainThread()){
            env.reportRuntimeError("enterEventMode can only be called by the main thread of the program");
            return null;
        }
        return EventLoop.of(env.getCurrentThread().getVM()).enterEventMode(env.getCurrentThread());
    }
}
