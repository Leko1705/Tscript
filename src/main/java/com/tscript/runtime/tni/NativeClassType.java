package com.tscript.runtime.tni;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.typing.*;

import java.util.*;

/**
 * The type of a native class declared in a module (see {@link NativeClass}).
 * <p>
 * Its constructor is compiled: it calls the native constructor with {@code CALL_SUPER} (which
 * creates the instance, see {@link #construct(TThread, List)}), adds the non-native members
 * to the instance ({@code EXTEND}) and runs the body of a non-native constructor. Until the
 * instance exists, the constructor runs with a {@link Pending} placeholder as its owner.
 */
public final class NativeClassType implements Type {

    /** A native member of the class as declared in Tscript. */
    public record NativeMember(String name, Visibility visibility, boolean mutable, int nativeIndex) {
        public boolean isMethod() {
            return nativeIndex != -1;
        }
    }

    /** The owner of the constructor of a native class before the native constructor ran. */
    public record Pending(NativeClassType type) implements TObject {
        @Override
        public Type getType() {
            return type;
        }

        @Override
        public Iterable<Member> getMembers() {
            return List.of();
        }
    }

    private final String name;
    private final String modulePath;
    private final boolean isAbstract;
    private final Function constructor;
    private final Visibility constructorVisibility;
    private final Member[] staticMembers;
    private final String[] layout;
    private final NativeMember[] nativeMembers;
    private final Map<String, Integer> instanceFields = new HashMap<>();
    private Module module;

    private volatile NativeClass implementation;

    /**
     * @param layout the names of the instance members by their address
     * @param nativeMembers the native instance members, provided by the Java implementation
     */
    public NativeClassType(String name, boolean isAbstract, Function constructor, Visibility constructorVisibility,
                           Member[] staticMembers, String[] layout, NativeMember[] nativeMembers, String modulePath) {
        this.name = name;
        this.isAbstract = isAbstract;
        this.constructor = Objects.requireNonNull(constructor);
        this.constructorVisibility = constructorVisibility;
        this.staticMembers = staticMembers;
        this.layout = layout;
        this.nativeMembers = nativeMembers;
        this.modulePath = modulePath;
        for (int i = 0; i < layout.length; i++)
            instanceFields.put(layout[i], i);
    }

    /** Sets the module that declares the class (its native table holds the native method declarations). */
    public void setModule(Module module) {
        this.module = module;
    }

    /**
     * The native constructor: creates the instance by the Java implementation and gives
     * its native members their declared visibility and parameters.
     * @return the instance or null if an error was reported
     */
    public NativeObject construct(TThread thread, List<TObject> arguments) {
        NativeClass impl = implementation(thread);
        if (impl == null) return null;

        NativeObject object = impl.construct(thread, arguments);
        if (object == null) return null;
        return attach(thread, impl, object) ? object : null;
    }

    /**
     * Makes an object, which was created by the Java implementation but not by the native
     * constructor, an instance of this class (e.g. the main thread, an instance of {@code Thread}).
     * @return false if an error was reported
     */
    public boolean adopt(TThread thread, NativeObject object) {
        if (object.nativeMembers().type == this) return true;
        NativeClass impl = implementation(thread);
        return impl != null && attach(thread, impl, object);
    }

    private boolean attach(TThread thread, NativeClass impl, NativeObject object) {
        NativeObject.Members members = object.nativeMembers();
        members.type = this;
        members.layout = layout;

        for (NativeMember declared : nativeMembers) {
            if (declared.isMethod()) {
                NativeFunction method = members.method(declared.name());
                if (method == null) {
                    thread.reportRuntimeError("native class " + name + ": the Java implementation "
                            + impl.getClass().getName() + " does not define the method '" + declared.name() + "'");
                    return false;
                }
                NativeFunction bound = method.bind(module.getNativeDeclaration(declared.nativeIndex()).getParameters(module.getPool()));
                bound.qualify(name + "." + declared.name());
                bound.setOwner(object);
                members.put(Member.of(declared.visibility(), false, declared.name(), bound));
            }
            else {
                Member field = members.member(declared.name());
                if (field == null) {
                    thread.reportRuntimeError("native class " + name + ": the Java implementation "
                            + impl.getClass().getName() + " does not define the field '" + declared.name() + "'");
                    return false;
                }
                members.put(new DeclaredMember(field, declared.visibility(), declared.mutable()));
            }
        }
        return true;
    }

    /** Links the instance of a native class to the object of the subclass it is the super object of. */
    public static void linkSubObject(NativeObject superObject, TObject subObject) {
        superObject.nativeMembers().subObject = subObject;
    }

    private NativeClass implementation(TThread thread) {
        NativeClass impl = implementation;
        if (impl != null) return impl;
        var projectFile = thread.getVM().projectFile;
        impl = projectFile != null
                ? projectFile.getNativeClass(modulePath, name)
                : com.tscript.projectfile.ProjectFile.getBuiltinNativeClass(modulePath, name);
        if (impl == null) {
            thread.reportRuntimeError("no Java implementation of the native class '" + name + "' found");
            return null;
        }
        implementation = impl;
        return impl;
    }

    @Override
    public String getName() {
        return name;
    }

    public String getModulePath() {
        return modulePath;
    }

    @Override
    public String getId() {
        return Type.super.getId() + modulePath;
    }

    @Override
    public Type getSuperType() {
        return null;
    }

    @Override
    public boolean isAbstract() {
        return isAbstract;
    }

    @Override
    public Map<String, Integer> getInstanceFields() {
        return instanceFields;
    }

    @Override
    public Parameters getParameters(TThread thread) {
        return constructor.getParameters(thread);
    }

    @Override
    public boolean isVirtual() {
        return constructor.isVirtual();
    }

    @Override
    public Metadata getMetadata() {
        return constructor.getMetadata();
    }

    @Override
    public Function getConstructor() {
        return constructor;
    }

    public Visibility getConstructorVisibility() {
        return constructorVisibility;
    }

    @Override
    public Iterable<Member> getMembers() {
        return Arrays.asList(staticMembers);
    }

    @Override
    public Member loadMember(int index) {
        return staticMembers[index];
    }

    @Override
    public synchronized TObject eval(TThread thread, List<TObject> params) {
        if (constructorVisibility != Visibility.PUBLIC) {
            TObject caller = thread.getFrame().getOwner();
            boolean valid = false;
            if (caller != null) {
                if (caller == this) valid = true;
                Type type = caller.getType();
                while (!valid && type != null) {
                    if (type == this) valid = true;
                    if (constructorVisibility == Visibility.PRIVATE) break;
                    type = type.getSuperType();
                }
            }
            if (!valid) {
                thread.reportRuntimeError("constructor has " + constructorVisibility.name().toLowerCase() + " access");
                return null;
            }
        }
        Function constructor = this.constructor.dup();
        constructor.setOwner(new Pending(this));
        return constructor.eval(thread, params);
    }

    @Override
    public String toString() {
        return getDisplayName();
    }


    /** A native field with the visibility and mutability of its declaration. */
    private record DeclaredMember(Member field, Visibility visibility, boolean mutable) implements Member {
        @Override
        public String getName() {
            return field.getName();
        }

        @Override
        public Visibility getVisibility() {
            return visibility;
        }

        @Override
        public boolean isMutable() {
            return mutable;
        }

        @Override
        public TObject get() {
            return field.get();
        }

        @Override
        public boolean set(TObject value, Environment env) {
            return field.set(value, env);
        }
    }
}
