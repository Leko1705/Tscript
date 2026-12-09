package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TInteger;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class NativeExit extends NativeFunction {


    @Override
    public String getName() {
        return "exit";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TObject exitCode = arguments.get(0);

        if (!(exitCode instanceof TInteger i)){
            env.reportRuntimeError("<Integer> is required fo exist code");
            return null;
        }

        env.getCurrentThread().getVM().exit(i.getValue());
        return Null.INSTANCE;
    }
}
