package com.tscript.compiler.impl.utils;

import com.tscript.compiler.source.tree.Modifier;
import com.tscript.compiler.source.utils.Location;
import com.tscript.runtime.core.Builtins;

import java.util.List;
import java.util.Set;

public abstract class Symbol implements Cloneable {

    public static final int NO_ADDRESS = -1;

    public enum Kind {
        VARIABLE,
        FUNCTION,
        CLASS,
        IMPORTED,
        BUILTIN,
        CLOSURE,
        ALIAS,
        UNKNOWN
    }


    public final Kind kind;

    public final Location location;

    public final String name;

    public final Scope owner;

    public Set<Modifier> modifiers;

    public int address;

    public boolean inSuperClass;


    Symbol(Kind kind, String name, Set<Modifier> modifiers, Scope owner, int addr, Location location) {
        this.kind = kind;
        this.name = name;
        this.owner = owner;
        this.modifiers = modifiers;
        this.address = addr;
        this.location = location;
    }

    public boolean isConstant() {
        return modifiers.contains(Modifier.CONSTANT);
    }

    public boolean isStatic() {
        return modifiers.contains(Modifier.STATIC);
    }

    public boolean isPrivate() {
        return modifiers.contains(Modifier.PRIVATE);
    }

    public boolean isProtected() {
        return modifiers.contains(Modifier.PROTECTED);
    }

    public boolean isPublic() {
        return modifiers.contains(Modifier.PUBLIC);
    }

    public boolean isNative() {
        return modifiers.contains(Modifier.NATIVE);
    }


    @Override
    public Symbol clone() {
        try {
            return (Symbol) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError();
        }
    }


    public static final class VarSymbol extends Symbol {

        public VarSymbol(String name, Set<Modifier> modifiers, Scope owner, int addr, Location location) {
            super(Kind.VARIABLE, name, modifiers, owner, addr, location);
        }

    }


    public static final class ClosureSymbol extends Symbol {

        public ClosureSymbol(String name, Set<Modifier> modifiers, Scope owner, int addr, Location location) {
            super(Kind.CLOSURE, name, modifiers, owner, addr, location);
        }

    }


    public static final class FunctionSymbol extends Symbol {

        public final Scope.FunctionScope subScope;

        public FunctionSymbol(String name, Set<Modifier> modifiers, Scope owner, int addr, Location location) {
            super(Kind.FUNCTION, name, modifiers, owner, addr, location);
            this.subScope = new Scope.FunctionScope(owner);
        }

        public boolean isAbstract(){
            return modifiers.contains(Modifier.ABSTRACT);
        }

        public boolean isOverridden(){
            return modifiers.contains(Modifier.OVERRIDDEN);
        }

    }


    public static final class ClassSymbol extends Symbol {

        public Symbol superClass;

        public final Scope.ClassScope subScope;

        public final int classIndex;

        public final boolean isNamespace;

        /** Whether the class declares a super class (also before {@link #superClass} is resolved). */
        public boolean declaresSuperClass;

        public ClassSymbol(String name, Set<Modifier> modifiers, Scope owner, int addr, int classIndex, boolean isNamespace, Location location) {
            super(Kind.CLASS, name, modifiers, owner, addr, location);
            this.subScope = new Scope.ClassScope(owner, this);
            this.classIndex = classIndex;
            this.isNamespace = isNamespace;
        }

        public boolean isAbstract(){
            return modifiers.contains(Modifier.ABSTRACT);
        }

    }

    public static final class Builtin extends Symbol {
        public Builtin(String name, Location location) {
            super(Kind.BUILTIN, name, Set.of(Modifier.CONSTANT), null, Builtins.indexOf(name), location);
        }
    }

    public static final class ImportedSymbol extends Symbol {
        public ImportedSymbol(String name, int addr, Location location) {
            super(Kind.IMPORTED, name, Set.of(), null, addr, location);
        }
    }

    /**
     * A name imported by a use directive: an alias of the path {@code a.b.c} it was imported from.
     * Every read and write of the name compiles like the expression {@code a.b.c} written at the
     * place of the directive (the root of the path is looked up in the scope of the directive).
     */
    public static final class AliasSymbol extends Symbol {

        /** The path the name was imported from, e.g. {@code [a, b, c]}. */
        public final List<String> path;

        /** The use directive that declares the alias. */
        public final TCTree.TCUseTree directive;

        /** The scope of the directive. */
        public final Scope scope;

        /**
         * The position of the directive in the source order of all directives: the root of the
         * path of an alias is looked up among the aliases of directives before it (in the same
         * scope and in enclosing blocks and functions).
         */
        public final int order;

        public AliasSymbol(String name, List<String> path, TCTree.TCUseTree directive, Scope scope, int order) {
            super(Kind.ALIAS, name, Set.of(), scope, NO_ADDRESS, directive.location);
            this.path = List.copyOf(path);
            this.directive = directive;
            this.scope = scope;
            this.order = order;
        }

        /**
         * Whether the directive is on the top level of a module or in a namespace: the name is
         * visible in the whole module or namespace, but only available once the directive was
         * executed (checked at runtime where that is not known at compile time). Names imported in
         * blocks, functions and lambdas are available after the directive in the source order.
         */
        public boolean isChecked() {
            return directive.moduleLevel;
        }

    }

    public static final class UnknownSymbol extends Symbol {
        public UnknownSymbol(String name, Location location) {
            super(Kind.UNKNOWN, name, Set.of(), null, 0, location);
        }
    }

}
