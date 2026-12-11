package com.tscript.compiler.impl.generation.compiled;

import com.tscript.compiler.impl.generation.compiled.pool.ConstantPool;
import com.tscript.compiler.source.utils.Version;

import java.util.List;

public interface CompiledFile extends CompiledUnit {

    String getModuleName();

    /** Sets the module name, e.g. the default name of a file without a {@code module} declaration. */
    void setModuleName(String name);

    Version getVersion();

    int getEntryPoint();

    List<GlobalVariable> getGlobalVariables();

    ConstantPool getConstantPool();

    List<CompiledFunction> getFunctions();

    List<CompiledClass> getClasses();

    /** The native function declarations, indexed by the operand of {@code LOAD_NATIVE}. */
    List<CompiledNative> getNatives();

    /** Debug info: the path of the source file, or an empty string if it is unknown. */
    String getSourceFile();

    void setSourceFile(String path);

    /**
     * Debug info: the included files whose code was compiled into this module; a NEW_LINE line
     * with file number {@code n > 0} (the bits above the lowest 20) is in the file {@code n-1}.
     */
    default List<String> getIncludedFiles() {
        return List.of();
    }



}
