package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.Null;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.typing.TString;

import javax.swing.*;
import java.util.List;

public final class NativePrompt extends NativeFunction {


    @Override
    public String getName() {
        return "prompt";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        String message = TNIUtils.toString(env, arguments.get(0));
        String defaultValue = TNIUtils.toString(env, arguments.get(1));
        if (message == null || defaultValue == null) return null;
        String response = Dialogs.useConsole()
                ? Dialogs.prompt(env, message, defaultValue)
                : JOptionPane.showInputDialog(null, message, defaultValue);
        if (response == null) return Null.INSTANCE;
        return new TString(response);
    }
}
