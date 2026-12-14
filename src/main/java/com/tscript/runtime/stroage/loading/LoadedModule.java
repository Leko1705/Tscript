package com.tscript.runtime.stroage.loading;

import com.tscript.runtime.stroage.FunctionArea;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.NativeDeclaration;
import com.tscript.runtime.stroage.Pool;
import com.tscript.runtime.stroage.TypeArea;
import com.tscript.runtime.typing.*;


import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LoadedModule implements Module {

    private final String path;
    private final String canonicalPath;
    private final int major;
    private final int minor;

    private final Pool pool;

    private final Member[] members;
    private final Map<String, Integer> namedMembers = new HashMap<>();

    private final Map<String, TObject> usedNames = new HashMap<>();

    private final int entryPoint;

    private boolean evaluated = false;

    private boolean loading = false;


    private final FunctionArea functionArea;
    private final TypeArea typeArea;
    private final NativeDeclaration[] natives;
    private final String sourceFile;
    private final String[] includedFiles;


    public LoadedModule(String path,
                        String canonicalPath,
                        int major,
                        int minor,
                        Pool pool,
                        Member[] members,
                        int entryPoint,
                        FunctionArea functionArea,
                        TypeArea typeArea,
                        NativeDeclaration[] natives,
                        String sourceFile,
                        String[] includedFiles) {
        this.path = path;
        this.canonicalPath = canonicalPath;
        this.major = major;
        this.minor = minor;
        this.pool = pool;
        this.members = members;
        for (int i = 0; i < members.length; i++) {
            namedMembers.put(members[i].getName(), i);
        }
        this.entryPoint = entryPoint;
        this.functionArea = functionArea;
        this.typeArea = typeArea;
        this.natives = natives;
        this.sourceFile = sourceFile;
        this.includedFiles = includedFiles;
    }

    @Override
    public Type getType() {
        return TYPE;
    }

    @Override
    public Member loadMember(String name) {
        int index = namedMembers.getOrDefault(name, -1);
        if (index == -1) return null;
        return members[index];
    }

    @Override
    public Member loadMember(int index) {
        return members[index];
    }

    @Override
    public Iterable<Member> getMembers() {
        return List.of(members);
    }

    @Override
    public String getDisplayName() {
        return "Module<" + canonicalPath + ">";
    }

    public String getPath() {
        return path;
    }

    public String getCanonicalPath() {
        return canonicalPath;
    }

    @Override
    public String getSourceFile() {
        return sourceFile;
    }

    @Override
    public String includedFileOf(int encodedLine) {
        if (encodedLine < 0) return null;
        int index = (encodedLine >>> LINE_BITS) - 1;
        return index >= 0 && index < includedFiles.length ? includedFiles[index] : null;
    }

    @Override
    public int getMinorVersion() {
        return minor;
    }

    @Override
    public int getMajorVersion() {
        return major;
    }
    

    public boolean storeUsedName(String name, TObject value) {
        return usedNames.put(name, value) != null;
    }

    public TObject loadUsedName(String name) {
        return usedNames.get(name);
    }

    @Override
    public Map<String, TObject> getUsedNames() {
        return java.util.Collections.unmodifiableMap(usedNames);
    }

    public Pool getPool() {
        return pool;
    }

    @Override
    public FunctionArea getFunctionArea() {
        return functionArea;
    }

    @Override
    public TypeArea getTypeArea() {
        return typeArea;
    }

    @Override
    public NativeDeclaration getNativeDeclaration(int index) {
        return natives[index];
    }


    public Function getEntryPoint() {
        Function function = functionArea.loadFunction(entryPoint);
        // the module code has no object it belongs to; frames need an owner nonetheless
        function.setOwner(function);
        return function;
    }

    public boolean isEvaluated() {
        return evaluated;
    }

    @Override
    public void setEvaluated() {
        evaluated = true;
        loading = true;
    }

    @Override
    public boolean isLoading() {
        return loading;
    }

    @Override
    public void setLoaded() {
        loading = false;
    }

    @Override
    public String toString() {
        return canonicalPath;
    }
}
