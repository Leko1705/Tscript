package com.tscript.runtime.stroage;

import com.tscript.runtime.core.VirtualFunction;

public interface FunctionArea {

    VirtualFunction loadFunction(int index);

    /** Creates the first function with the given name, or returns {@code null}. */
    default VirtualFunction findFunction(String name) {
        return null;
    }

}
