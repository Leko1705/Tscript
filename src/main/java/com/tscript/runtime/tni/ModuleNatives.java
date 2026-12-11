package com.tscript.runtime.tni;

import java.util.HashMap;
import java.util.Map;

/** The natives registered for one module. */
public final class ModuleNatives implements NativeRegistry {

    private final String module;
    private final Map<String, NativeFunction> functions = new HashMap<>();
    private final Map<String, NativeClass> classes = new HashMap<>();

    public ModuleNatives(String module) {
        this.module = module;
    }

    public String module() {
        return module;
    }

    @Override
    public void function(NativeFunction function) {
        if (functions.putIfAbsent(function.getName(), function) != null)
            throw new IllegalStateException("native function '" + function.getName() + "' of module '" + module + "' is registered twice");
    }

    @Override
    public void nativeClass(NativeClass nativeClass) {
        if (classes.putIfAbsent(nativeClass.getName(), nativeClass) != null)
            throw new IllegalStateException("native class '" + nativeClass.getName() + "' of module '" + module + "' is registered twice");
    }

    /** Registers the natives of a module. */
    void register(NativeModule natives) {
        natives.register(this);
    }

    public NativeFunction getFunction(String name) {
        return functions.get(name);
    }

    public NativeClass getNativeClass(String name) {
        return classes.get(name);
    }
}
