package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeRegistry;

/** The natives of the module {@code java} (java.tscript of the tdk): the bridge to Java classes. */
public final class JavaNatives implements NativeModule {

    @Override
    public String module() {
        return "java";
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.function(new LoadJavaClass());
        registry.function(new DropJavaClass());
        registry.function(new IsJavaType());
        registry.function(new ToJavaString());
    }
}
