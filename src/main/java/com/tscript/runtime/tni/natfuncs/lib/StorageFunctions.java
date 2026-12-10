package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The builtins {@code exists}, {@code load}, {@code save} and {@code listKeys} of the
 * reference implementation, which access a persistent key/value storage (see {@link Storage}).
 */
public final class StorageFunctions {

    private StorageFunctions() {
    }

    public static List<NativeFunction> all() {
        return List.of(new Exists(), new Load(), new Save(), new ListKeys());
    }

    private static String key(Environment env, String function, TObject key) {
        if (key instanceof TString s) return s.getValue();
        env.reportRuntimeError(LibFunction.mismatch(function, "key", "a String", key));
        return null;
    }

    private static TObject ioError(Environment env, IOException e) {
        env.reportRuntimeError("can not access the storage " + Storage.file() + ": " + e.getMessage());
        return null;
    }

    private static final class Exists extends NativeFunction {
        @Override
        public String getName() {
            return "exists";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            String key = key(env, "exists", arguments.get(0));
            if (key == null) return null;
            try {
                return TBoolean.of(Storage.exists(key));
            }
            catch (IOException e) {
                return ioError(env, e);
            }
        }
    }

    private static final class Load extends NativeFunction {
        @Override
        public String getName() {
            return "load";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            String key = key(env, "load", arguments.get(0));
            if (key == null) return null;
            try {
                TObject value = Storage.load(key);
                if (value == null) env.reportRuntimeError("there is no saved value for the key '" + key + "'");
                return value;
            }
            catch (IOException e) {
                return ioError(env, e);
            }
        }
    }

    private static final class Save extends NativeFunction {
        @Override
        public String getName() {
            return "save";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            String key = key(env, "save", arguments.get(0));
            if (key == null) return null;
            try {
                Storage.save(key, arguments.get(1));
                return Null.INSTANCE;
            }
            catch (Storage.NotStorableException e) {
                env.reportRuntimeError("can not save the value: " + e.getMessage());
                return null;
            }
            catch (IOException e) {
                return ioError(env, e);
            }
        }
    }

    private static final class ListKeys extends NativeFunction {
        @Override
        public String getName() {
            return "listKeys";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            try {
                List<TObject> keys = new ArrayList<>();
                for (String key : Storage.keys()) keys.add(new TString(key));
                return new TArray(keys);
            }
            catch (IOException e) {
                return ioError(env, e);
            }
        }
    }
}
