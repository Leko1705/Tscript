package com.tscript.runtime.tni;

import com.tscript.runtime.typing.Member;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.typing.Type;
import com.tscript.runtime.typing.Visibility;

import java.util.*;

/**
 * An instance of a native class (see {@link NativeClass}). Implementations keep one
 * {@link Members} object, which holds the members of the instance:
 * <pre>{@code
 * public class Counter implements NativeObject {
 *     private final Members members = new Members();
 *
 *     public Counter(int start) {
 *         members.defineField("count", TInteger.of(start));
 *         members.defineMethod(new NativeFunction() {
 *             public String getName() { return "increment"; }
 *             public TObject evaluate(Environment env, List<TObject> args) { ... }
 *         });
 *     }
 *
 *     public Members nativeMembers() { return members; }
 * }
 * }</pre>
 * An interface instead of a base class, so that existing Java classes can be instances.
 */
public interface NativeObject extends TObject {

    /** The members of this object; always the same object. */
    Members nativeMembers();

    @Override
    default Type getType() {
        return nativeMembers().type;
    }

    @Override
    default Iterable<Member> getMembers() {
        return nativeMembers().members.values();
    }

    @Override
    default Member loadMember(String name) {
        return nativeMembers().members.get(name);
    }

    /** Index based access of the methods of the class (the addresses the compiler assigns). */
    @Override
    default Member loadMember(int index) {
        Members members = nativeMembers();
        return members.members.get(members.layout[index]);
    }

    @Override
    default void addMember(Member member) {
        Members members = nativeMembers();
        if (members.members.containsKey(member.getName()))
            throw new IllegalStateException("member '" + member.getName() + "' already exists");
        members.members.put(member.getName(), member);
    }


    /**
     * The members of a native object. The Java implementation defines the native members
     * ({@link #defineField(String, TObject)}, {@link #defineMethod(NativeFunction)}) when
     * the object is created; the runtime gives them the visibility and mutability of their
     * Tscript declarations and adds the non-native members.
     */
    final class Members {

        private final Map<String, Member> members = new LinkedHashMap<>();
        private final Map<String, NativeFunction> methods = new HashMap<>();

        Type type;
        String[] layout = new String[0];

        /** The object of a subclass whose super object this object is, if any. */
        TObject subObject;

        /** Defines (or redefines) a native field with the given initial value. */
        public void defineField(String name, TObject value) {
            Member existing = members.get(name);
            if (existing != null) {
                existing.set(value, null);
                return;
            }
            members.put(name, Member.of(Visibility.PUBLIC, true, name, Objects.requireNonNull(value)));
        }

        /** The value of a field (native or not) or null if there is none. */
        public TObject getField(String name) {
            Member member = members.get(name);
            return member == null ? null : member.get();
        }

        /** Sets the value of a field (native or not). */
        public void setField(String name, TObject value) {
            Member member = members.get(name);
            if (member == null) defineField(name, value);
            else member.set(Objects.requireNonNull(value), null);
        }

        /**
         * Defines a native method. Its name is {@link NativeFunction#getName()}, its
         * parameters are those of the Tscript declaration and its owner is the object.
         */
        public void defineMethod(NativeFunction method) {
            methods.put(method.getName(), Objects.requireNonNull(method));
        }

        /** The type of the object (set by the runtime when the object was constructed). */
        public Type getType() {
            return type;
        }

        /** The object of the subclass if this object is the super object of an instance of a subclass. */
        public TObject getSubObject() {
            return subObject;
        }

        // ---- used by the runtime ----

        NativeFunction method(String name) {
            return methods.get(name);
        }

        boolean hasMember(String name) {
            return members.containsKey(name);
        }

        Member member(String name) {
            return members.get(name);
        }

        void put(Member member) {
            members.put(member.getName(), member);
        }
    }

}
