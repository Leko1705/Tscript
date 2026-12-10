package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.TString;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class NativeAssert extends NativeFunction {
    @Override
    public String getName() {
        return "assert";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TObject data = arguments.get(0);
        if (!TNIUtils.isTrue(data)){
            TObject message = arguments.get(1);
            if (message instanceof TString s && s.getValue().isEmpty())
                env.reportRuntimeError("assertion failed");
            else
                env.reportRuntimeError(message);
            return null;
        }
        return Null.INSTANCE;
    }
}
