package com.tscript.runtime.tni;

import com.tscript.runtime.typing.TObject;

import java.util.List;

/**
 * The Java implementation of a class declared {@code native} in Tscript:
 * <pre>{@code
 * native class Counter {
 * public:
 *     native constructor(start = 0);
 *     native var count;
 *     native function increment();
 *     function twice() { increment(); increment(); }   # non-native members are allowed
 * }
 * }</pre>
 * The implementation is registered in a project file like a native function
 * ({@code native com.example.CounterClass}) and connected to the declaration by
 * {@link #getName() its name}.
 * <p>
 * The instances are created by {@link #construct(Environment, List)}, the native constructor.
 * It defines the native members (see {@link NativeObject.Members}); the runtime then adds the
 * non-native members of the declaration to the instance. The parameters of native methods
 * and of the native constructor are always declared in Tscript, as for native functions.
 */
public abstract class NativeClass {

    /** The name of the class as declared in Tscript. */
    public abstract String getName();

    /**
     * The native constructor: creates a new instance with all native fields and native
     * methods the Tscript declaration declares.
     * @param env the environment
     * @param arguments the arguments of the native constructor (with the default values of its
     *                  declaration filled in), or of the {@code super(...)} call of a non-native
     *                  constructor
     * @return the new instance or {@code null} if an error was reported
     */
    public abstract NativeObject construct(Environment env, List<TObject> arguments);

}
