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
    /** the included files whose code is part of this module (debug info) */
    private final List<String> includedFiles = new ArrayList<>();

    /** Bits of a line number in {@link #encodeLine(int, String)}; the bits above hold the file. */
    public static final int LINE_BITS = 20;

    /**
     * The line number as stored in NEW_LINE: the lower {@link #LINE_BITS} bits are the line,
     * the bits above are 0 for the module's own source file, else 1 + the index of the
     * included file in {@link #getIncludedFiles()}.
     */
    public int encodeLine(int line, String file) {
        if (file == null) return line;
        int index = includedFiles.indexOf(file);
        if (index < 0) {
            index = includedFiles.size();
            includedFiles.add(file);
        }
        if (index + 1 >= (1 << (31 - LINE_BITS)) || line >= (1 << LINE_BITS)) return line;
        return ((index + 1) << LINE_BITS) | line;
    }

    @Override
    public List<String> getIncludedFiles() {
        return includedFiles;
    }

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
        // major version 8: arguments and the items of Array and Dictionary literals are pushed
        // from left to right (the last one on top)
        // major version 9: CONTAINER_READ and CONTAINER_WRITE take the container below the key
        // major version 10: DUP2 and SWAP, compound assignments evaluate their target once
        // major version 11: ROT replaces SWAP, assignments evaluate the value before the target
        // major version 12: classes name their enclosing class (LOAD_STATIC/STORE_STATIC search it)
        // major version 13: DISPATCH_INTERNAL (formerly LOAD_ABSTRACT) also for this.m of methods
        // major version 14: CHECK_USED replaces USE and USE_MEMBERS (use directives are resolved
        // by the compiler), globals have specs (visibility and mutability) as class members
        // major version 15: LOAD_GLOBAL and STORE_GLOBAL address the globals with two bytes
        return new Version(0, 15);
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
