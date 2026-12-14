package com.tscript.runtime.stroage;

import com.tscript.runtime.typing.Function;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.typing.Type;

public interface Module extends TObject {

    Type TYPE =
            Type.newBuilder("Module")
                    .setConstructor((env, params) -> {
                        throw new AssertionError("Module is abstract");
                    })
                    .setAbstract(true)
                    .build();

    String getPath();

    String getCanonicalPath();

    /** Debug info: the path of the source file this module was compiled from, or {@code null}. */
    default String getSourceFile() {
        return null;
    }

    /** Bits of the line in a NEW_LINE operand; the bits above number the included file (0: own file). */
    int LINE_BITS = 20;

    /** The line of a NEW_LINE operand (see {@link #LINE_BITS}). */
    static int lineOf(int encodedLine) {
        return encodedLine < 0 ? encodedLine : encodedLine & ((1 << LINE_BITS) - 1);
    }

    /**
     * Debug info: the source file of a NEW_LINE operand if the line is in a file included by
     * this module's source, else {@code null} (the line is in {@link #getSourceFile()}).
     */
    default String includedFileOf(int encodedLine) {
        return null;
    }

    @Override
    default String getDisplayName() {
        return "Module<" + getCanonicalPath() + ">";
    }

    int getMinorVersion();

    int getMajorVersion();

    boolean storeUsedName(String name, TObject value);

    TObject loadUsedName(String name);

    /** The names imported into this module ({@code from lib import f;}), for debuggers. */
    default java.util.Map<String, TObject> getUsedNames() {
        return java.util.Map.of();
    }


    Function getEntryPoint();

    /** Whether the code of the module ran or runs now (see {@link #isLoading()}). */
    boolean isEvaluated();

    /** Marks the module as evaluated: its code runs now, see {@link #setLoaded()}. */
    void setEvaluated();

    /**
     * Whether the code of the module runs now: an import of it then comes from a module that it
     * imports (a cycle) and sees only what it defined so far.
     */
    default boolean isLoading() {
        return false;
    }

    /** Marks the end of the code of the module. */
    default void setLoaded() {
    }


    Pool getPool();

    FunctionArea getFunctionArea();

    TypeArea getTypeArea();

    /** The native function declaration with the given index (the operand of {@code LOAD_NATIVE}). */
    NativeDeclaration getNativeDeclaration(int index);

}
