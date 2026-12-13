package com.tscript.compiler.impl.generation.compiled;

import com.tscript.compiler.impl.utils.Visibility;

/**
 * A global of a module (a member of the module). Its visibility applies to accesses from other
 * modules: a private global (e.g. the flag {@code use#N} of a use directive) can only be used by
 * the code of its own module.
 */
public class GlobalVariable {

    public final String name;
    public final boolean isMutable;
    public final Visibility visibility;

    public GlobalVariable(String name, boolean isMutable) {
        this(name, isMutable, Visibility.PUBLIC);
    }

    public GlobalVariable(String name, boolean isMutable, Visibility visibility) {
        this.name = name;
        this.isMutable = isMutable;
        this.visibility = java.util.Objects.requireNonNull(visibility);
    }
}
