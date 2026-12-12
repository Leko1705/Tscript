package com.tscript.runtime.tni.natfuncs.std.threading;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;

/**
 * The natives of the module {@code threading} (threading.tscript of the tdk): the classes
 * {@code Thread} and {@code Lock}. They are part of the runtime (they use its internals), like Python's builtin
 * module {@code sys}.
 */
public final class ThreadingNatives implements NativeModule {

    @Override
    public String module() {
        return "threading";
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.nativeClass(new ThreadClass());
        registry.nativeClass(new LockClass());
        registry.function(new NativeCurrentThread());
    }
}
