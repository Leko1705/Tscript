package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;

import javax.swing.*;
import java.util.List;

public final class NativeAlert extends NativeFunction {

    @Override
    public String getName() {
        return "alert";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        String message = TNIUtils.toString(env, arguments.get(0));
        if (message == null) return null;
        if (Dialogs.useConsole()) Dialogs.alert(env, message);
        else JOptionPane.showMessageDialog(null, message);
        return Null.INSTANCE;
    }
}
