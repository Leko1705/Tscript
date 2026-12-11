package com.tscript.runtime.tni;

/** Collects the natives of a module, see {@link NativeModule#register(NativeRegistry)}. */
public interface NativeRegistry {

    /** Registers the implementation of a {@code native function} (by its {@link NativeFunction#getName() name}). */
    void function(NativeFunction function);

    /** Registers the implementation of a {@code native class} (by its {@link NativeClass#getName() name}). */
    void nativeClass(NativeClass nativeClass);
}
