package com.tscript.compiler.impl.generation.compiled;

import com.tscript.compiler.impl.utils.Visibility;

import java.util.List;

public interface CompiledClass extends CompiledUnit {

    int getIndex();

    String getName();

    int getSuperIndex();

    /** @return the index of the class this class is declared in, or -1 */
    default int getEnclosingIndex() {
        return -1;
    }

    boolean isAbstract();

    /** Whether the class is a native class (implemented by a {@code NativeClass} of the runtime). */
    default boolean isNative() {
        return false;
    }

    Constructor getConstructor();

    int getStaticInitializerIndex();

    List<Member> getStaticMembers();

    List<Member> getInstanceMembers();


    class Member {

        public static Member of(int index, String name, Visibility visibility, boolean isMutable){
            return new Member(index, name, visibility, isMutable, false, -1);
        }

        /**
         * A native member of a native class, provided by the Java implementation.
         * @param nativeIndex the index of the declaration of a native method in the native
         *                    table of the file, or -1 for a native field
         */
        public static Member ofNative(int index, String name, Visibility visibility, boolean isMutable, int nativeIndex){
            return new Member(index, name, visibility, isMutable, true, nativeIndex);
        }


        public final int index;
        public final String name;
        public final Visibility visibility;
        public final boolean isMutable;
        public final boolean isNative;
        public final int nativeIndex;

        private Member(int index, String name, Visibility visibility, boolean isMutable, boolean isNative, int nativeIndex) {
            this.index = index;
            this.name = name;
            this.visibility = visibility;
            this.isMutable = isMutable;
            this.isNative = isNative;
            this.nativeIndex = nativeIndex;
        }

    }


    record Constructor(Visibility visibility, int index) {
    }

}
