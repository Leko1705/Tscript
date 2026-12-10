package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.generation.compiled.CompiledClass;
import com.tscript.compiler.impl.generation.compiled.CompiledFile;
import com.tscript.compiler.impl.generation.compiled.CompiledFunction;
import com.tscript.compiler.impl.generation.compiled.CompiledNative;
import com.tscript.compiler.impl.generation.compiled.GlobalVariable;
import com.tscript.compiler.impl.generation.compiled.pool.ConstantPool;
import com.tscript.compiler.source.utils.Version;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CompFile implements CompiledFile {

    public List<GlobalVariable> globals = new ArrayList<>();
    public String moduleName;
    public int entryPoint;
    public final Pool pool = new Pool();
    public final Set<CompFunc> functions = new HashSet<>();
    public final Set<CompClass> classes = new HashSet<>();
    public final List<CompiledNative> natives = new ArrayList<>();
    private String sourceFile = "";

    @Override
    public String getModuleName() {
        return moduleName;
    }

    @Override
    public void setModuleName(String name) {
        this.moduleName = java.util.Objects.requireNonNull(name);
    }

    @Override
    public Version getVersion() {
        // major version 3: modules contain a native table, LOAD_NATIVE indexes into it
        // major version 4: debug info (local variable tables, source file)
        // major version 5: EXTEND has a flags operand, native classes
        return new Version(0, 5);
    }

    @Override
    public String getSourceFile() {
        return sourceFile;
    }

    @Override
    public void setSourceFile(String path) {
        this.sourceFile = java.util.Objects.requireNonNull(path);
    }

    @Override
    public int getEntryPoint() {
        return entryPoint;
    }

    @Override
    public List<GlobalVariable> getGlobalVariables() {
        return globals;
    }

    @Override
    public ConstantPool getConstantPool() {
        return pool;
    }

    @Override
    public List<CompiledFunction> getFunctions() {
        return new ArrayList<>(functions);
    }

    @Override
    public List<CompiledClass> getClasses() {
        return new ArrayList<>(classes);
    }

    @Override
    public List<CompiledNative> getNatives() {
        return natives;
    }
}
