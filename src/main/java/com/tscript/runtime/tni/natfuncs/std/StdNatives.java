package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;
import com.tscript.runtime.tni.natfuncs.api4j.DropJavaClass;
import com.tscript.runtime.tni.natfuncs.api4j.IsJavaType;
import com.tscript.runtime.tni.natfuncs.api4j.LoadJavaClass;
import com.tscript.runtime.tni.natfuncs.api4j.ToJavaString;
import com.tscript.runtime.tni.natfuncs.std.threading.NativeCurrentThread;
import com.tscript.runtime.tni.natfuncs.std.threading.ThreadClass;

/**
 * The natives of the module {@code std} (std.tscript of the tdk). They are part of the runtime
 * (they use its internals), like Python's builtin module {@code sys}.
 */
public final class StdNatives implements NativeModule {

    @Override
    public String module() {
        return "std";
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.nativeClass(new ThreadClass());
        registry.function(new NativeCurrentThread());
        registry.function(new LoadJavaClass());
        registry.function(new DropJavaClass());
        registry.function(new IsJavaType());
        registry.function(new ToJavaString());
    }
}
