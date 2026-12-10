package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;

import java.util.List;

/**
 * terminate(): ends the program immediately, as in the reference implementation
 * (equivalent to exit(0)).
 */
public final class NativeTerminate extends NativeFunction {

    @Override
    public String getName() {
        return "terminate";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        env.getCurrentThread().getVM().exit(0);
        return Null.INSTANCE;
    }
}
