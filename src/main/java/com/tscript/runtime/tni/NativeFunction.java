package com.tscript.runtime.tni;

import com.tscript.runtime.core.ExecutionException;
import com.tscript.runtime.core.NativeFrame;
import com.tscript.runtime.core.TThread;
import com.tscript.runtime.typing.Function;
import com.tscript.runtime.typing.Member;
import com.tscript.runtime.typing.Parameters;
import com.tscript.runtime.typing.TObject;

import java.util.List;
import java.util.Objects;


/**
 * The Java implementation of a function declared {@code native} in Tscript.
 * <p>
 * An implementation never declares its parameters: they are always declared in
 * Tscript, either in a module ({@code native function line(x1, y1, x2, y2);}) or in
 * the {@link Prelude}. {@link #evaluate(Environment, List)} receives all arguments,
 * with default values already filled in, in the declared order.
 * <p>
 * An implementation is connected to its declaration either
 * <ul>
 *     <li>by the runtime, which calls {@link #bind(Parameters)} when the declaration
 *     is loaded (natives of modules and builtin functions), or</li>
 *     <li>by passing a {@link Prelude.Ref} to the constructor (methods of builtin types).</li>
 * </ul>
 */
public abstract class NativeFunction extends Function implements Cloneable {

    private final Prelude.Ref declaration;

    /** The qualified name if it is not the one of the declaration, see {@link #qualify(String)}. */
    private String qualifiedName;

    /** The metadata (with the qualified name), created on demand. */
    private Metadata metadata;

    private Parameters parameters;

    /**
     * Creates an implementation whose parameters are bound later by {@link #bind(Parameters)}.
     */
    protected NativeFunction() {
        this.declaration = null;
    }

    /**
     * Creates an implementation of a native declared in the prelude.
     * @param declaration the declaration, e.g. {@code Prelude.ref("String.find")}
     */
    protected NativeFunction(Prelude.Ref declaration) {
        this.declaration = Objects.requireNonNull(declaration);
    }


    public abstract String getName();

    @Override
    public String getQualifiedName() {
        if (qualifiedName != null) return qualifiedName;
        if (declaration != null) return declaration.getQualifiedName();
        return getName();
    }

    /**
     * Sets the qualified name, e.g. {@code Socket.send} for a method of a native class.
     * @return this function
     */
    public NativeFunction qualify(String qualifiedName) {
        this.qualifiedName = Objects.requireNonNull(qualifiedName);
        this.metadata = null;
        return this;
    }

    /**
     * Evaluates this function.
     * @param env the environment
     * @param arguments the arguments in the order of the Tscript declaration
     * @return the result or {@code null} if an error was reported
     */
    public abstract TObject evaluate(Environment env, List<TObject> arguments);

    /**
     * Returns a copy of this implementation that uses the parameters of the given
     * Tscript declaration.
     */
    public NativeFunction bind(Parameters declared) {
        NativeFunction copy = clone();
        copy.parameters = Objects.requireNonNull(declared);
        return copy;
    }

    @Override
    public final Parameters getParameters(TThread thread) {
        Parameters p = parameters;
        if (p == null) {
            if (declaration == null)
                throw new ExecutionException("native function '" + getName() + "' is not bound to a Tscript declaration");
            parameters = p = declaration.parameters();
        }
        return p;
    }

    @Override
    public final boolean isVirtual() {
        return false;
    }

    @Override
    public Metadata getMetadata() {
        // the name in stack traces (one class may implement several functions, e.g. LibFunction)
        Metadata m = metadata;
        if (m == null) metadata = m = new NativeMetadata(getQualifiedName());
        return m;
    }

    @Override
    public final TObject eval0(TThread thread, List<TObject> params) {
        NativeFrame frame = new NativeFrame(this);
        thread.frameStack.push(frame);
        TObject result = evaluate(thread, params);
        if (result == null) return null;
        thread.frameStack.pollFirst();
        return result;
    }

    @Override
    public Iterable<Member> getMembers() {
        return List.of();
    }

    @Override
    public Function dup() {
        return clone();
    }

    @Override
    public NativeFunction clone() {
        try {
            return (NativeFunction) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new ExecutionException("clone error in " + getClass().getName());
        }
    }


    private record NativeMetadata(String name) implements Metadata {

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean isVirtual() {
            return false;
        }
    }
}
