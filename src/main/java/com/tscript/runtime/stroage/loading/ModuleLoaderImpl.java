package com.tscript.runtime.stroage.loading;

import com.tscript.runtime.core.*;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.LocalVariable;
import com.tscript.runtime.stroage.NativeDeclaration;
import com.tscript.runtime.stroage.Pool;
import com.tscript.runtime.tni.NativeClassType;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.utils.Conversion;
import com.tscript.runtime.utils.Tuple;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;

public class ModuleLoaderImpl implements ModuleLoader, LoadingConstants {

    private final FilePathResolver resolver;
    private final HashMap<String, Module> cache;

    private final HashMap<String, Integer> moduleIndices;
    private final ArrayList<Module> modules;

    /** the names of modules that were not found (an import tries the prefixes of its name) */
    private final java.util.Set<String> missing = new java.util.HashSet<>();

    public ModuleLoaderImpl(FilePathResolver resolver) {
        this.resolver = resolver;
        this.cache = new HashMap<>();
        this.modules = new ArrayList<>();
        this.moduleIndices = new HashMap<>();
    }


    @Override
    public synchronized Module loadModule(File[] rootPaths, String[] moduleName) throws ModuleLoadingException {
        String canonicalPath = makeCanonicalFilePath(moduleName);
        Module module = cache.get(canonicalPath);
        if (module != null) return module;
        if (missing.contains(canonicalPath)) throw new ModuleNotFoundException(InternalRuntimeErrorMessages.canNotFindModule(canonicalPath));
        File file = resolver.resolve(rootPaths, moduleName);
        if (file == null) {
            missing.add(canonicalPath);
            throw new ModuleNotFoundException(InternalRuntimeErrorMessages.canNotFindModule(canonicalPath));
        }
        module = loadModule(file);
        cache.put(canonicalPath, module);

        int index = modules.size();
        modules.add(module);
        moduleIndices.put(canonicalPath, index);

        return module;
    }

    @Override
    public Module loadModule(int index) throws ModuleLoadingException {
        try {
            return modules.get(index);
        }
        catch (Exception e) {
            throw new ModuleLoadingException(InternalRuntimeErrorMessages.canNotFindModule(String.valueOf(index)));
        }
    }

    @Override
    public int indexOf(String[] moduleName) {
        String canonicalPath = makeCanonicalFilePath(moduleName);
        return moduleIndices.get(canonicalPath);
    }

    private static String makeCanonicalFilePath(String[] path){
        StringBuilder sb = new StringBuilder(path[0]);
        for (int i = 1; i < path.length; i++){
            sb.append(".").append(path[i]);
        }
        return sb.toString();
    }

    public Module loadModule(File file) throws ModuleLoadingException {
        LazyReader reader = new LazyReader(file);

        // skip the magic number.
        // Was checked earlier in filePathResolving.
        reader.readInt();

        String canonicalPath = reader.readString();

        int minor = reader.read();
        int major = reader.read();
        if (major < LoadingConstants.MIN_MAJOR_VERSION)
            throw new ModuleLoadingException("module '" + canonicalPath + "' was compiled for an older runtime"
                    + " (bytecode version " + major + "." + minor + "); please recompile it");

        int entryPoint = Conversion.from2Bytes(reader.read(), reader.read());

        Member[] members = loadGlobalNamedRegisters(reader);

        Pool pool = loadPool(reader);
        LoadedFunctionArea functionArea = loadFunctions(reader);

        ModuleProxy moduleProxy = new ModuleProxy(pool);
        // the functions need their module when types are loaded (constructors with default
        // parameters load the default values from the pool)
        for (LoadedFunctionArea.VirtualMetadataImpl metadata : functionArea.data) {
            metadata.module = moduleProxy;
        }

        LoadedTypeArea typeArea = loadTypes(reader, functionArea, canonicalPath, moduleProxy);
        NativeDeclaration[] natives = loadNatives(reader);
        String sourceFile = reader.readString();
        String[] includedFiles = new String[Conversion.from2Bytes(reader.read(), reader.read())];
        for (int i = 0; i < includedFiles.length; i++) includedFiles[i] = reader.readString();

        moduleProxy.module = new LoadedModule(
                file.getPath(),
                canonicalPath,
                major,
                minor,
                pool,
                members,
                entryPoint,
                functionArea,
                typeArea,
                natives,
                sourceFile.isEmpty() ? null : sourceFile,
                includedFiles);

        return moduleProxy;
    }

    private Member[] loadGlobalNamedRegisters(LazyReader reader) throws ModuleLoadingException {
        int globalAmount = Conversion.from2Bytes(reader.read(), reader.read());
        Member[] members = new Member[globalAmount];
        for (int i = 0; i < globalAmount; i++) {
            String name = reader.readString();
            // the specs as for class members: the visibility (for accesses from other modules)
            // and whether the global is mutable
            byte specs = reader.read();
            members[i] = Member.of(getVisibility(specs), isMutable(specs), name, Null.INSTANCE);
        }
        return members;
    }

    private Pool loadPool(LazyReader reader) throws ModuleLoadingException {
        int size = reader.readInt();
        PoolBuilder builder = new PoolBuilder(size);

        for (int i = 0; i < size; i++) {
            int id = Conversion.from2Bytes(reader.read(), reader.read());
            byte type = reader.read();
            switch (type) {
                case POOL_TYPE_INT -> builder.put(id, new PoolBuilder.IntEntry(reader.readInt()));
                case POOL_TYPE_REAL -> builder.put(id, new PoolBuilder.RealEntry(reader.readDouble()));
                case POOL_TYPE_STRING -> builder.put(id, new PoolBuilder.StringEntry(reader.readString()));
                case POOL_TYPE_BOOL -> builder.put(id, new PoolBuilder.BooleanEntry(TBoolean.of(reader.read() == 1)));
                case POOL_TYPE_NULL -> builder.put(id, new PoolBuilder.NullEntry());
                case POOL_TYPE_RANGE -> builder.put(id, new PoolBuilder.RangeEntry(reader.read(), reader.read(), reader.read(), reader.read()));
                case POOL_TYPE_ARRAY -> {
                    int length = Conversion.from2Bytes(reader.read(), reader.read());
                    byte[] references = new byte[length * 2];
                    for (int j = 0; j < references.length; j++) references[j] = reader.read();
                    builder.put(id, new PoolBuilder.ArrayEntry(references));
                }
                case POOL_TYPE_DICTIONARY -> {
                    int length = Conversion.from2Bytes(reader.read(), reader.read());
                    byte[] references = new byte[length * 4];
                    for (int j = 0; j < references.length; j++) references[j] = reader.read();
                    builder.put(id, new PoolBuilder.DictionaryEntry(references));
                }
                case POOL_TYPE_UTF8 -> builder.put(id, new PoolBuilder.UTF8Entry(reader.readString()));
            }
        }

        return builder;
    }

    private LoadedFunctionArea loadFunctions(LazyReader reader) throws ModuleLoadingException {
        int functionAmount = Conversion.from2Bytes(reader.read(), reader.read());
        LoadedFunctionArea area = new LoadedFunctionArea(functionAmount);

        for (int i = 0; i < functionAmount; i++) {
            int id = Conversion.from2Bytes(reader.read(), reader.read());
            String name = reader.readString();
            Tuple<String, Integer>[] params = loadParams(reader);
            int stackSize = Conversion.from2Bytes(reader.read(), reader.read());
            int locals = Conversion.from2Bytes(reader.read(), reader.read());
            byte[][] instructions = loadInstructions(reader);
            LocalVariable[] localVariables = loadLocalVariables(reader);
            area.data[id] = new LoadedFunctionArea.VirtualMetadataImpl(name, stackSize, locals, instructions, params, localVariables);
        }

        return area;
    }

    private LocalVariable[] loadLocalVariables(LazyReader reader) throws ModuleLoadingException {
        int amount = Conversion.from2Bytes(reader.read(), reader.read());
        LocalVariable[] variables = new LocalVariable[amount];
        for (int i = 0; i < amount; i++) {
            String name = reader.readString();
            int slot = Conversion.from2Bytes(reader.read(), reader.read());
            int start = reader.readInt();
            int end = reader.readInt();
            variables[i] = new LocalVariable(name, slot, start, end);
        }
        return variables;
    }

    private NativeDeclaration[] loadNatives(LazyReader reader) throws ModuleLoadingException {
        int amount = Conversion.from2Bytes(reader.read(), reader.read());
        NativeDeclaration[] natives = new NativeDeclaration[amount];
        for (int i = 0; i < amount; i++) {
            String name = reader.readString();
            natives[i] = new NativeDeclaration(name, loadParams(reader));
        }
        return natives;
    }

    @SuppressWarnings("unchecked")
    private Tuple<String, Integer>[] loadParams(LazyReader reader) throws ModuleLoadingException {
        int paramCount = Conversion.from2Bytes(reader.read(), reader.read());
        Tuple<String, Integer>[] params = new Tuple[paramCount];

        for (int j = 0; j < paramCount; j++) {
            String paramName = reader.readString();
            int addr = -1;
            if (reader.read() == 1)
                addr = Conversion.from2Bytes(reader.read(), reader.read());
            params[j] = new Tuple<>(paramName, addr);
        }

        return params;
    }

    private byte[][] loadInstructions(LazyReader reader) throws ModuleLoadingException {
        int amount = reader.readInt();
        byte[][] instructions = new byte[amount][];

        for (int i = 0; i < amount; i++) {
            byte opcodeByte = reader.read();
            Opcode opc = Opcode.of(opcodeByte);
            if (opc == null)
                throw new UnsupportedOperationException("opcode " + opcodeByte);
            byte[] args = new byte[1 + opc.argc];

            args[0] = opc.b;
            for (int k = 0; k < opc.argc; k++)
                args[k+1] = reader.read();

            instructions[i] = args;
        }

        return instructions;
    }

    private LoadedTypeArea loadTypes(LazyReader reader, LoadedFunctionArea functionArea, String moduleCanonicalPath, ModuleProxy module) throws ModuleLoadingException {
        int typeAmount = Conversion.from2Bytes(reader.read(), reader.read());
        LoadedTypeArea area = new LoadedTypeArea(typeAmount);

        int[] inheritors = new int[typeAmount];
        int[] enclosings = new int[typeAmount];

        for (int i = 0; i < typeAmount; i++) {
            int id = Conversion.from2Bytes(reader.read(), reader.read());

            String name = reader.readString();

            int superIndex;
            if (reader.read() == 0)
                superIndex = -1;
            else
                superIndex = Conversion.from2Bytes(reader.read(), reader.read());
            inheritors[id] = superIndex;

            int classFlags = reader.read();
            boolean isAbstract = (classFlags & 1) != 0;
            boolean isNative = (classFlags & 2) != 0;
            enclosings[id] = (classFlags & 4) != 0
                    ? Conversion.from2Bytes(reader.read(), reader.read())
                    : -1;

            Function constructor = null;
            Visibility constructorVisibility = Visibility.PUBLIC;

            if (reader.read() != 0) {
                int index = Conversion.from2Bytes(reader.read(), reader.read());
                constructor = functionArea.loadFunction(index);
                constructorVisibility = getVisibility(reader.read());
            }

            Function staticBlock = loadSpecialTypeMethod(reader, functionArea);

            int staticMemberAmount = Conversion.from2Bytes(reader.read(), reader.read());
            Member[] staticMembers = readMembers(reader, staticMemberAmount);

            int instanceMemberAmount = Conversion.from2Bytes(reader.read(), reader.read());
            List<NativeClassType.NativeMember> nativeMembers = new ArrayList<>();
            Member[] instanceMembers = readMembers(reader, instanceMemberAmount, nativeMembers);

            if (isNative) {
                String[] layout = new String[instanceMembers.length];
                for (int k = 0; k < layout.length; k++) layout[k] = instanceMembers[k].getName();
                NativeClassType type = new NativeClassType(name, isAbstract, constructor, constructorVisibility,
                        staticMembers, layout, nativeMembers.toArray(new NativeClassType.NativeMember[0]), moduleCanonicalPath);
                type.setModule(module);
                area.virtualTypes[id] = type;
            }
            else {
                area.virtualTypes[id] = new VirtualType(name, isAbstract, constructor, constructorVisibility, staticMembers, instanceMembers, moduleCanonicalPath);
            }
            area.unloadedStaticBlocks[id] = staticBlock;
        }

        for (int id = 0; id < typeAmount; id++) {
            if (enclosings[id] != -1)
                ((VirtualType) area.virtualTypes[id]).setEnclosingType(area.virtualTypes[enclosings[id]]);
        }

        for (int id = 0; id < typeAmount; id++) {
            int ref = inheritors[id];
            if (ref == -1) continue;
            VirtualType type = (VirtualType) area.virtualTypes[id];
            Type superType = area.virtualTypes[ref];
            type.setSuperType(superType);
            type.notifySuperTypeInitialized();
        }

        return area;
    }

    private VirtualFunction loadSpecialTypeMethod(LazyReader reader, LoadedFunctionArea functionArea) throws ModuleLoadingException {
        if (reader.read() == 0) return null;
        int index = Conversion.from2Bytes(reader.read(), reader.read());
        return functionArea.loadFunction(index);
    }

    private Member[] readMembers(LazyReader reader, int amount) throws ModuleLoadingException {
        return readMembers(reader, amount, null);
    }

    /**
     * @param nativeMembers receives the native members (of native classes): fields (specs bit 16)
     *                      and methods (bit 32, followed by the index of their native declaration)
     */
    private Member[] readMembers(LazyReader reader, int amount, List<NativeClassType.NativeMember> nativeMembers) throws ModuleLoadingException {
        Member[] members = new Member[amount];
        for (int j = 0; j < amount; j++) {
            String memberName = reader.readString();
            byte specs = reader.read();

            Visibility visibility = getVisibility(specs);
            boolean isMutable = isMutable(specs);
            int nativeIndex = -1;
            if ((specs & 32) != 0)
                nativeIndex = Conversion.from2Bytes(reader.read(), reader.read());
            if ((specs & (16 | 32)) != 0 && nativeMembers != null)
                nativeMembers.add(new NativeClassType.NativeMember(memberName, visibility, isMutable, nativeIndex));

            members[j] = Member.of(visibility, isMutable, memberName, Null.INSTANCE);
        }
        return members;
    }

    private Visibility getVisibility(byte specs){
        if (specs % 2 == 1) return Visibility.PUBLIC;
        else if (((specs >> 1) & 1) == 1) return Visibility.PROTECTED;
        else if (((specs >> 2) & 1) == 1) return Visibility.PRIVATE;
        return Visibility.PUBLIC;
    }

    private boolean isMutable(byte specs){
        return ((specs >> 3) & 1) == 1;
    }

    private static class LazyReader {
        private final InputStream reader;

        private LazyReader(File file) {
            try{
                reader = new FileInputStream(file);
            }
            catch (IOException e) {
                throw new AssertionError();
            }
        }

        public byte read() throws ModuleLoadingException {
            try {
                int c = reader.read();
                if (c == -1) throw new ModuleLoadingException("unexpected end of file");
                return (byte) c;
            }
            catch (IOException e){
                throw new ModuleLoadingException(e.getMessage());
            }
        }

        private int readInt() throws ModuleLoadingException {
            return Conversion.fromBytes(read(), read(), read(), read());
        }

        private double readDouble() throws ModuleLoadingException {
            byte[] bytes = {
                    read(), read(), read(), read(),
                    read(), read(), read(), read()};
            return ByteBuffer.wrap(bytes).getDouble();
        }

        private String readString() throws ModuleLoadingException {
            // strings are written as null terminated UTF-8
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte b;
            while ((b = read()) != '\0')
                bytes.write(b);
            return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
        }

    }


}
