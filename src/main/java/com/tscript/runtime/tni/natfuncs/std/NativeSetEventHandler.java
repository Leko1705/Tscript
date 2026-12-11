package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.view.EventLoop;
import com.tscript.runtime.view.GraphicsContext;
import com.tscript.runtime.view.View;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.*;

import java.util.List;

public final class NativeSetEventHandler extends NativeFunction {

    @Override
    public String getName() {
        return "setEventHandler";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TObject event = arguments.get(0);

        if (!(event instanceof TString s)){
            env.reportRuntimeError("event must be type of String");
            return null;
        }

        TObject handler = arguments.get(1);

        if (!(handler instanceof Function) && handler != Null.INSTANCE){
            env.reportRuntimeError("handler must be null or a function");
            return null;
        }

        String eventEncoding = s.getValue();
        if (!EventLoop.EVENTS.contains(eventEncoding)) {
            env.reportRuntimeError("unknown event '" + eventEncoding + "'; known events are " + new java.util.TreeSet<>(EventLoop.EVENTS));
            return null;
        }

        EventLoop.of(env.getCurrentThread().getVM()).setHandler(eventEncoding, handler);
        // canvas events need the canvas to be shown
        if (eventEncoding.startsWith("canvas.") && handler != Null.INSTANCE)
            GraphicsContext.of(env.getCurrentThread().getVM()).display(View.CANVAS);

        return Null.INSTANCE;
    }
}
