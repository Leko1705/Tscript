package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import java.util.List;

public final class IsJavaType extends NativeFunction {

    @Override
    public String getName() {
        return "isJavaType";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        TObject obj = arguments.get(0);
        return TBoolean.of(obj instanceof JavaType);
    }
}
