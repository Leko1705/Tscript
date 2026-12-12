package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.core.TerminationListener;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.typing.Member;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class JavaAPIStateManager implements TerminationListener {

    private static final Map<TscriptVM, JavaAPIStateManager> pool = new HashMap<>();

    public static JavaAPIStateManager getInstance(TscriptVM vm) {
        // threads of a program (e.g. a net.Server in the background) use it concurrently
        synchronized (pool) {
            return pool.computeIfAbsent(vm, k -> new JavaAPIStateManager(vm));
        }
    }


    private final Map<Class<?>, JavaType> types = new HashMap<>();
    private final TscriptVM vm;

    private JavaAPIStateManager(TscriptVM vm) {
        this.vm = vm;
        vm.addTerminationListener(this);
    }

    @Override
    public void onTermination(TscriptVM vm) {
        synchronized (pool) {
            vm.removeTerminationListener(pool.remove(vm));
        }
    }

    synchronized JavaType getType(Class<?> clazz) {
        if (types.containsKey(clazz)) {
            return types.get(clazz);
        }
        JavaType type = new JavaType(clazz, vm);
        types.put(clazz, type);
        type.init();
        return type;
    }

    public synchronized void drop(Class<?> clazz) {
        types.remove(clazz);
    }
}
