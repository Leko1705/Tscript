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

    boolean isEvaluated();

    void setEvaluated();


    Pool getPool();

    FunctionArea getFunctionArea();

    TypeArea getTypeArea();

    /** The native function declaration with the given index (the operand of {@code LOAD_NATIVE}). */
    NativeDeclaration getNativeDeclaration(int index);

}
