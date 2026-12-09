package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.core.ExecutionException;
import com.tscript.runtime.core.NativeFrame;
import com.tscript.runtime.core.TThread;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.typing.*;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.StringJoiner;

/**
 * A method of a Java object. It is not a native function: its parameters can not be
 * declared in Tscript, because the overload to call is chosen by Java reflection from
 * the arguments. It therefore only accepts positional arguments.
 */
class JavaMethod extends Function implements Member, Cloneable, Callable.Metadata {

    private final String name;
    private final JavaInstanceObject instance;
    private final JavaInvocationTree methodTree;

    protected JavaMethod(String name, JavaInstanceObject instance) {
        this.name = name;
        this.instance = instance;
        methodTree = new JavaInvocationTree();

        setOwner(instance);
    }

    protected void extend(Method method) {
        methodTree.add(new MethodInvocation(method));
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isVirtual() {
        return false;
    }

    @Override
    public Metadata getMetadata() {
        return this;
    }

    @Override
    public Parameters getParameters(TThread thread) {
        // the parameters depend on the chosen overload
        return Parameters.EMPTY;
    }

    @Override
    public Iterable<Member> getMembers() {
        return List.of();
    }

    @Override
    public Function dup() {
        try {
            return (Function) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new ExecutionException("clone error in " + getClass().getName());
        }
    }

    @Override
    public TObject eval0(TThread thread, List<TObject> params) {
        thread.frameStack.push(new NativeFrame(this));
        TObject result = evaluate(thread, params);
        if (result == null) return null;
        thread.frameStack.pop();
        return result;
    }

    @Override
    public Visibility getVisibility() {
        return Visibility.PUBLIC;
    }

    @Override
    public boolean isMutable() {
        return false;
    }

    @Override
    public TObject get() {
        return this;
    }

    @Override
    public boolean set(TObject value, Environment env) {
        return false;
    }

    @Override
    public TObject call(TThread thread, List<TObject> arguments) {
        return evaluate(thread, arguments);
    }

    @Override
    public TObject call(TThread thread, List<String> names, List<TObject> arguments) {
        thread.reportRuntimeError(APIUtils.requirePositionalArgsMsg());
        return null;
    }

    public TObject evaluate(Environment env, List<TObject> arguments) {

        Invokable invokable = methodTree.getMethod(arguments.iterator());

        if (invokable == null) {
            String msg = "can not resolve method with signature: " + instance.instance.getClass().getSimpleName() + "#" + name;
            StringJoiner joiner = new StringJoiner(", ", "(", ")");
            for (TObject argument : arguments) {
                joiner.add(argument.getType().getName());
            }
            msg += joiner.toString();
            env.reportRuntimeError(msg);
            return null;
        }

        Object result;

        try {
            Object[] args = APIUtils.prepareParameters(invokable, arguments);
            result = invokable.invoke(instance.instance, args);
        }
        catch (Throwable e){
            env.reportRuntimeError("error while running java method: " + e.getClass().getName() + " -> " + e.getMessage());
            return null;
        }

        return APIUtils.toTObject(result, env.getCurrentThread().getVM());
    }


    private record MethodInvocation(Method method) implements Invokable {

        @Override
        public Object invoke(Object obj, Object[] args) throws Throwable {
            try {
                return method.invoke(obj, args);
            }
            catch (InvocationTargetException ex){
                throw ex.getTargetException();
            }
        }

        @Override
        public Class<?>[] getParameterTypes() {
            return method.getParameterTypes();
        }
    }

}
