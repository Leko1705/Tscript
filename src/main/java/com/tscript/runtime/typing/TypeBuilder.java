package com.tscript.runtime.typing;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.Prelude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class TypeBuilder {


    public interface Constructor {
        TObject eval(Environment env, List<TObject> args);
    }


    private final String name;
    private boolean isAbstract;
    private Type superType;
    private final List<Member> members;
    private Constructor constructorImpl;


    protected TypeBuilder(String name) {
        this.name = Objects.requireNonNull(name);
        this.isAbstract = false;
        this.members = new ArrayList<>();
    }

    public TypeBuilder setAbstract(boolean isAbstract) {
        this.isAbstract = isAbstract;
        return this;
    }

    public TypeBuilder addMember(Member member) {
        Objects.requireNonNull(member);
        members.add(member);
        return this;
    }

    public TypeBuilder setSuperType(Type superType) {
        this.superType = superType;
        return this;
    }

    public TypeBuilder setConstructor(Constructor constructor) {
        this.constructorImpl = Objects.requireNonNull(constructor);
        return this;
    }

    /**
     * Builds the type. The parameters of the constructor of a non-abstract type are
     * declared in the {@link Prelude} ({@code native constructor(...)} of the native
     * class with the type's name).
     */
    public Type build() {
        return new NativeType(isAbstract ? null : Prelude.ref(name + Prelude.CONSTRUCTOR));
    }


    private class NativeType implements Type {

        private final ConstructorImpl constructor;
        private final Prelude.Ref constructorDeclaration;
        private final boolean isAbstract = TypeBuilder.this.isAbstract;

        private NativeType(Prelude.Ref constructorDeclaration) {
            this.constructorDeclaration = constructorDeclaration;
            this.constructor = new ConstructorImpl(this);
        }

        private Parameters parameters() {
            // abstract types can not be instantiated, so their constructor has no declaration
            return constructorDeclaration == null ? Parameters.EMPTY : constructorDeclaration.parameters();
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Type getSuperType() {
            return superType;
        }

        @Override
        public boolean isAbstract() {
            return isAbstract;
        }

        @Override
        public Map<String, Integer> getInstanceFields() {
            return Map.of();
        }

        @Override
        public Parameters getParameters(TThread thread) {
            return parameters();
        }

        @Override
        public boolean isVirtual() {
            return false;
        }

        @Override
        public Iterable<Member> getMembers() {
            return members;
        }

        @Override
        public Function getConstructor() {
            return constructor;
        }

        @Override
        public TObject eval(TThread thread, List<TObject> params) {
            return constructorImpl.eval(thread, params);
        }

    }


    private class ConstructorImpl extends Function implements Callable.Metadata {

        private final String constructorName = name + "@constructor";
        private final NativeType type;

        private ConstructorImpl(NativeType type) {
            this.type = type;
        }

        @Override
        public Function dup() {
            return new ConstructorImpl(type);
        }

        @Override
        public TObject eval0(TThread thread, List<TObject> params) {
            return constructorImpl.eval(thread, params);
        }

        @Override
        public Parameters getParameters(TThread thread) {
            return type.parameters();
        }

        @Override
        public Metadata getMetadata() {
            return this;
        }

        @Override
        public Iterable<Member> getMembers() {
            return List.of();
        }

        @Override
        public boolean isVirtual() {
            return false;
        }

        @Override
        public String name() {
            return constructorName;
        }
    }
}
