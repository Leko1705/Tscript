package com.tscript.runtime.stroage;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.core.VirtualType;
import com.tscript.runtime.typing.Type;

public interface TypeArea {

    /**
     * Loads the type with the given index (a {@link VirtualType} or, for native classes,
     * a {@link com.tscript.runtime.tni.NativeClassType}); its static block runs on first load.
     * @return the type or null if an error occurred in the static block
     */
    Type loadType(TThread thread, int index);

}
