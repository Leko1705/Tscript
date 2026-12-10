package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.core.VirtualObject;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeClassType;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.typing.TObject;

import java.util.List;

/**
 * {@code static native function currentThread();} of the native class {@code Thread}: the
 * thread itself (or the object of the subclass of Thread it was created for).
 */
public final class NativeCurrentThread extends NativeFunction {

    @Override
    public String getName() {
        return "currentThread";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TThread thread = env.getCurrentThread();
        // the owner of a static method is its class; threads not created by the Thread
        // constructor (the main thread) become instances when they are asked for
        if (getOwner() instanceof NativeClassType type && !type.adopt(thread, thread))
            return null;
        TObject object = thread;
        while (true) {
            TObject sub = object instanceof NativeObject n ? n.nativeMembers().getSubObject()
                    : object instanceof VirtualObject v ? v.subObject : null;
            if (sub == null) return object;
            object = sub;
        }
    }
}
