package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.view.EventLoop;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class NativeQuitEventMode extends NativeFunction {

    @Override
    public String getName() {
        return "quitEventMode";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        EventLoop events = EventLoop.of(env.getCurrentThread().getVM());
        if (!events.isInEventMode()) {
            env.reportRuntimeError("quitEventMode can only be called in event mode (see enterEventMode)");
            return null;
        }
        events.quitEventMode(arguments.get(0));
        return Null.INSTANCE;
    }
}
