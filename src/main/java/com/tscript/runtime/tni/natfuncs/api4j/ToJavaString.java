package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.TObject;

import java.util.List;

/**
 * {@code java.toJavaString(str)}: the Java object of the string (a {@code java.lang.String}),
 * whose Java methods can be called, e.g. {@code java.toJavaString("abc").matches("a.*")}.
 * Values of other types are converted to strings first.
 */
public final class ToJavaString extends NativeFunction {

    @Override
    public String getName() {
        return "toJavaString";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        String string = TNIUtils.toString(env, arguments.get(0));
        if (string == null) return null;
        var vm = env.getCurrentThread().getVM();
        JavaType type = JavaAPIStateManager.getInstance(vm).getType(String.class);
        return new JavaInstanceObject(type, string, vm);
    }
}
