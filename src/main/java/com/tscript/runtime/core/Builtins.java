package com.tscript.runtime.core;

import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;
import com.tscript.runtime.tni.natfuncs.lib.*;
import com.tscript.runtime.tni.natfuncs.std.*;
import com.tscript.runtime.typing.*;

import java.util.*;

/**
 * The builtins: everything a program can use without import.
 * <p>
 * The names, their order (the index used by {@code LOAD_BUILTIN}) and the parameters
 * of the builtin functions are declared in the {@link Prelude}. This class only maps
 * each declaration to its Java implementation.
 */
public class Builtins {

    private static final Map<String, Integer> indexMap = new HashMap<>();
    private static final List<TObject> builtins = new ArrayList<>();

    /** The Java implementations of the builtins declared in the prelude. */
    private static Map<String, TObject> implementations() {
        Map<String, TObject> map = new HashMap<>();

        for (Type type : List.of(Type.TYPE, Null.TYPE, TInteger.TYPE, TReal.TYPE, TBoolean.TYPE,
                TString.TYPE, Function.TYPE, Range.TYPE, TArray.TYPE, TDictionary.TYPE)) {
            map.put(type.getName(), type);
        }

        for (NativeFunction function : List.of(
                new NativePrint(),
                new NativeExit(),
                new NativeAlert(),
                new NativeAssert(),
                new NativeConfirm(),
                new NativeDeepcopy(),
                new NativeError(),
                new NativeLocalTime(),
                new NativePrompt(),
                new NativeSame(),
                new NativeTime(),
                new NativeVersion(),
                new NativeWait(),
                new NativeSetEventHandler(),
                new NativeEnterEventMode(),
                new NativeQuitEventMode(),
                new NativeTerminate())) {
            map.put(function.getName(), function);
        }

        for (NativeFunction function : StorageFunctions.all())
            map.put(function.getName(), function);

        // the builtin namespaces
        for (Type namespace : List.of(MathLib.create(), TurtleLib.create(), CanvasLib.create(), AudioLib.create()))
            map.put(namespace.getName(), namespace);

        return map;
    }

    private static void registerBuiltin(String name, TObject builtin) {
        indexMap.put(name, indexMap.size());
        builtins.add(builtin);
    }

    @JITSensitive
    public static TObject load(int index){
        return builtins.get(index);
    }

    public static int indexOf(String name){
        return indexMap.getOrDefault(name, -1);
    }

    public static boolean hasBuiltin(TObject o) {
        return builtins.contains(o);
    }

    static {
        Map<String, TObject> implementations = implementations();

        for (String name : Prelude.builtinNames()) {
            TObject implementation = implementations.remove(name);
            if (implementation == null)
                throw new IllegalStateException(Prelude.RESOURCE + " declares the builtin '" + name
                        + "' but the runtime has no implementation for it");
            if (implementation instanceof NativeFunction function)
                implementation = function.bind(Prelude.parameters(name));
            if (implementation instanceof Type type && !type.isAbstract() && !Prelude.declares(name + Prelude.CONSTRUCTOR))
                throw new IllegalStateException(Prelude.RESOURCE + " declares no constructor for the builtin type '" + name + "'");
            registerBuiltin(name, implementation);
        }

        if (!implementations.isEmpty())
            throw new IllegalStateException("the builtins " + implementations.keySet()
                    + " are not declared in " + Prelude.RESOURCE);
    }

}
