package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TObject;

import javax.swing.*;
import java.util.List;

public final class NativeConfirm extends NativeFunction {

    @Override
    public String getName() {
        return "confirm";
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        String message = TNIUtils.toString(env, arguments.get(0));
        if (message == null) return null;
        if (Dialogs.useConsole()) return TBoolean.of(Dialogs.confirm(env, message));
        int dialogResult = JOptionPane.showConfirmDialog(null, message, "Tscript", JOptionPane.YES_NO_OPTION);
        if(dialogResult == JOptionPane.YES_OPTION){
            return TBoolean.TRUE;
        }
        else {
            return TBoolean.FALSE;
        }
    }
}
