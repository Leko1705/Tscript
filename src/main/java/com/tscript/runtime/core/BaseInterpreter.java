package com.tscript.runtime.core;

import com.tscript.projectfile.ProjectFile;
import com.tscript.runtime.stroage.FunctionArea;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.NativeDeclaration;
import com.tscript.runtime.stroage.TypeArea;
import com.tscript.runtime.stroage.loading.ModuleLoader;
import com.tscript.runtime.stroage.loading.ModuleLoadingException;
import com.tscript.runtime.stroage.loading.ModuleNotFoundException;
import com.tscript.runtime.stroage.Pool;
import com.tscript.runtime.tni.NativeClassType;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.utils.Conversion;

import java.io.File;
import java.util.*;

public class BaseInterpreter implements Interpreter {

    private final TThread thread;

    public BaseInterpreter(TThread thread) {
        this.thread = thread;
    }

    @Override
    public TThread getCurrentThread() {
        return thread.getCurrentThread();
    }

    @Override
    public void reportRuntimeError(TObject message) {
        thread.reportRuntimeError(message);
    }

    @Override
    public TObject call(Callable called, List<TObject> arguments) {
        return thread.call0(called, arguments);
    }

    @Override
    public void pushNull() {
        thread.push(Null.INSTANCE);
    }

    @Override
    public void pushInt(byte value) {
        thread.push(new TInteger(value));
    }

    @Override
    public void pushBool(byte value) {
        thread.push(TBoolean.of(value == 1));
    }

    @Override
    public void loadConst(byte b1, byte b2) {
        Module module = thread.topVirtualFrame().getModule();
        Pool pool = module.getPool();
        thread.push(pool.loadConstant(b1, b2));
    }

    @Override
    public void loadNative(byte b1, byte b2) {
        Module module = thread.topVirtualFrame().getModule();
        NativeDeclaration declaration = module.getNativeDeclaration(Conversion.from2Bytes(b1, b2));
        String name = declaration.getName();

        ProjectFile projectFile = thread.getVM().projectFile;
        String moduleName = module.getCanonicalPath();
        NativeFunction func = projectFile != null
                ? projectFile.getNative(moduleName, name)
                : ProjectFile.getBuiltinNative(moduleName, name);

        if (func == null){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.noSuchNativeFunctionFound(name));
            return;
        }

        // a fresh copy per load: it gets the declared parameters and its own owner
        thread.push(func.bind(declaration.getParameters(module.getPool())));
    }

    @Override
    public void loadVirtual(byte b1, byte b2) {
        Module module = thread.topVirtualFrame().getModule();
        FunctionArea functionArea = module.getFunctionArea();
        int index = Conversion.from2Bytes(b1, b2);
        VirtualFunction func = functionArea.loadFunction(index);
        func.setOwner(func);
        thread.push(func);
    }

    @Override
    public void loadBuiltin(byte b, byte b1) {
        int index = Conversion.from2Bytes(b, b1);
        TObject object = Builtins.load(index);
        thread.push(object);
    }

    @Override
    public void loadType(byte b1, byte b2) {
        Module module = thread.topVirtualFrame().getModule();
        TypeArea typeArea = module.getTypeArea();
        int index = Conversion.from2Bytes(b1, b2);
        Type type = typeArea.loadType(thread, index);
        if (thread.frameStack.isEmpty())
            // exception in static block occurred
            return;
        thread.push(type);
    }

    @Override
    public void buildType(byte b1, byte b2) {
        Module module = thread.topVirtualFrame().getModule();
        TypeArea typeArea = module.getTypeArea();
        int index = Conversion.from2Bytes(b1, b2);
        Type loaded = typeArea.loadType(thread, index);

        if (thread.frameStack.isEmpty())
            // exception in static block occurred
            return;

        // only classes with a super class are built (native classes have none)
        VirtualType type = (VirtualType) loaded;

        TObject superType = thread.pop();
        if (type.superType == null){
            if (!(superType instanceof Type st)){
                thread.reportRuntimeError("can not bind super type because " + superType + " is not a type");
                return;
            }
            type.superType = st;
        }
        thread.push(type);
    }

    @Override
    public void pushThis() {
        thread.push(thread.getFrame().getOwner());
    }

    @Override
    public void pop() {
        thread.pop();
    }

    @Override
    public void newLine(int line) {
        thread.topVirtualFrame().setLine(line);
    }

    @Override
    public void loadGlobal(byte address) {
        Module module = thread.topVirtualFrame().getModule();
        TObject value = module.loadMember(address).get();
        thread.push(value);
    }

    @Override
    public void storeGlobal(byte address) {
        TObject value = thread.pop();
        Module module = thread.topVirtualFrame().getModule();
        module.loadMember(address).set(value, thread);
    }

    @Override
    public void loadLocal(byte address) {
        thread.push(thread.topVirtualFrame().load(address));
    }

    @Override
    public void storeLocal(byte address) {
        thread.topVirtualFrame().store(address, thread.pop());
    }

    @Override
    public void loadExternal(byte b1, byte b2) {
        TObject lookedUp = thread.pop();
        Member member = loadMemberFromExternal(lookedUp, b1, b2);
        if (member == null) return;
        thread.push(member.get());
    }

    @Override
    public void storeExternal(byte b1, byte b2) {
        TObject lookedUp = thread.pop();
        Member member = loadMemberFromExternal(lookedUp, b1, b2);
        if (member == null) return;

        if (!member.isMutable()){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.invalidMutability(member.getName()));
            return;
        }

        member.set(thread.pop(), thread);
    }

    @Override
    public void loadInternal(byte b1, byte b2) {
        TObject owner = thread.getFrame().getOwner();
        Member member = owner.loadMember(Conversion.from2Bytes(b1, b2));
        thread.push(member.get());
    }

    @Override
    public void storeInternal(byte b1, byte b2) {
        TObject owner = thread.getFrame().getOwner();
        TObject value = thread.pop();
        Member member = owner.loadMember(Conversion.from2Bytes(b1, b2));
        member.set(value, thread);
    }

    @Override
    public void loadSuper(byte b1, byte b2) {
        TObject owner = thread.getFrame().getOwner();
        Member member = loadMemberFromSuper(owner, b1, b2);
        if (member == null) return;
        thread.push(member.get());
    }

    @Override
    public void storeSuper(byte b1, byte b2) {
        TObject owner = thread.getFrame().getOwner();
        Member member = loadMemberFromSuper(owner, b1, b2);
        if (member == null) return;

        if (!member.isMutable()){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.invalidMutability(member.getName()));
            return;
        }

        member.set(thread.pop(), thread);
    }

    @Override
    public void loadStatic(byte b1, byte b2) {
        Member member = loadStaticMember(b1, b2);
        if (member == null) return;
        thread.push(member.get());
    }

    @Override
    public void storeStatic(byte b1, byte b2) {
        Member member = loadStaticMember(b1, b2);
        if (member == null) return;
        member.set(thread.pop(), thread);
    }

    private Member loadStaticMember(byte b1, byte b2) {
        String name = getUtf8Constant(b1, b2);
        TObject owner = thread.getFrame().getOwner();

        // the class of the code, its superclasses, then the classes it is nested in
        Type cls = owner instanceof Type t ? t : owner.getType();
        while (cls != null) {
            Type type = cls;
            while (type != null) {
                Member member = type.loadMember(name);
                if (member != null) return member;
                type = type.getSuperType();
            }
            cls = cls instanceof VirtualType v ? v.getEnclosingType() : null;
        }

        thread.reportRuntimeError(InternalRuntimeErrorMessages.canNotFindStaticMember(name));
        return null;
    }

    @Override
    public void containerRead() {
        // the container is pushed before the key
        TObject key = thread.pop();
        TObject candidate = thread.pop();
        if (!(candidate instanceof ContainerAccessibleObject accessible)){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.notAccessible(candidate));
            return;
        }
        TObject accessed = accessible.readFromContainer(thread, key);
        if (accessed == null)
            return;
        thread.push(accessed);
    }

    @Override
    public void containerWrite() {
        // pushed in the order container, key, value
        TObject value = thread.pop();
        TObject key = thread.pop();
        TObject candidate = thread.pop();

        if (!(candidate instanceof ContainerWriteableObject writeable)){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.notWriteable(candidate));
            return;
        }
        writeable.writeToContainer(thread, key, value);
    }

    @Override
    public void dispatchInternal(byte b1, byte b2) {
        String methodName = getUtf8Constant(b1, b2);
        TObject owner = thread.getFrame().getOwner();

        Member member = dispatchedMember(owner, methodName);

        if (member == null || member.get() == Null.INSTANCE){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.noSuchAbstractImplementationFound(methodName));
            return;
        }

        if (!(member.get() instanceof Callable)){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.notCallable(member.get()));
            return;
        }

        thread.push(member.get());
    }

    /**
     * The member a method call through 'this' ({@code this.m()}, or {@code m()} for an abstract
     * method) is dispatched to, like a virtual call in Java: the member of the most derived class,
     * searched from the complete object upwards. Private members of other classes than the one
     * of the running method are skipped.
     * @param owner the owner of the running method (the part of the object of its class)
     * @return the member or null if there is none
     */
    public static Member dispatchedMember(TObject owner, String name) {
        Type caller = owner.getType();
        for (TObject part = completeObject(owner); part != null; part = part.getSuper()) {
            Member member = part.loadMember(name);
            if (member != null && (member.getVisibility() != Visibility.PRIVATE || part.getType() == caller))
                return member;
        }
        return null;
    }

    @Override
    public void binaryOperation(Opcode opcode) {
        TObject right = thread.pop();
        TObject left = thread.pop();
        TObject result;
        try {
            result = ALU.performBinaryOperation(left, right, opcode, thread);
        }
        catch (ALU.ArithmeticFault fault) {
            thread.reportRuntimeError(fault.getMessage());
            return;
        }
        if (result == null){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.invalidBinaryOperation(left, right, opcode));
            return;
        }
        thread.push(result);
    }

    @Override
    public void not() {
        performUnaryOperation(Opcode.NOT);
    }

    @Override
    public void negate() {
        performUnaryOperation(Opcode.NEG);
    }

    @Override
    public void posivate() {
        performUnaryOperation(Opcode.POS);
    }

    private void performUnaryOperation(Opcode opcode) {
        TObject value = thread.pop();
        TObject result = ALU.performUnaryOperation(value, opcode);
        if (result == null){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.invalidUnaryOperation(value, opcode));
            return;
        }
        thread.push(result);
    }

    @Override
    public void equals(boolean shouldBeEqual) {
        TObject first = thread.pop();
        TObject second = thread.pop();
        boolean areEqual = TNIUtils.areEqual(first, second);
        TBoolean b = TBoolean.of(areEqual == shouldBeEqual);
        thread.push(b);
    }

    @Override
    public void getType() {
        TObject object = thread.pop();
        Type type = object.getType();
        thread.push(type);
    }

    /**
     * Removes the given number of elements from the op-stack: operands like arguments and the
     * items of literals are pushed from left to right, so the last one is on top.
     *
     * @return the removed elements in the order they were pushed
     */
    protected List<TObject> popInOrder(int count) {
        TObject[] elements = new TObject[count];
        for (int i = count - 1; i >= 0; i--) elements[i] = thread.pop();
        return new ArrayList<>(Arrays.asList(elements));
    }

    @Override
    public void makeArray(int size) {
        thread.push(new TArray(popInOrder(size)));
    }

    @Override
    public void makeDict(int size) {
        // key and value of each entry, the last entry on top
        List<TObject> keysAndValues = popInOrder(2 * size);
        Map<TObject, TObject> content = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.size(); i += 2) {
            content.put(keysAndValues.get(i), keysAndValues.get(i + 1));
        }
        thread.push(new TDictionary(content));
    }

    @Override
    public void makeRange() {
        TObject to = thread.pop();
        TObject from = thread.pop();

        if (!(from instanceof TInteger f)) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.canNotBuildRangeFrom(from));
            return;
        }

        if (!(to instanceof TInteger t)) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.canNotBuildRangeFrom(to));
            return;
        }

        Range range = new Range(f, t);
        thread.push(range);
    }

    @Override
    public void jumpTo(byte b1, byte b2) {
        thread.topVirtualFrame().jumpTo(Conversion.from2Bytes(b1, b2));
    }

    @Override
    public void branch(byte b1, byte b2, boolean ifTrue) {
        TObject object = thread.pop();
        if (TNIUtils.isTrue(object) == ifTrue) {
            jumpTo(b1, b2);
        }
    }

    @Override
    public void getIterator() {
        TObject candidate = thread.pop();
        if (!(candidate instanceof IterableObject iterable)){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.notIterable(candidate));
            return;
        }
        thread.push(iterable.iterator());
    }

    @Override
    public void branchIterator(byte b1, byte b2) {
        IteratorObject itr = (IteratorObject) thread.pop();
        if (!itr.hasNext()){
            jumpTo(b1, b2);
            return;
        }
        thread.push(itr);
    }

    @Override
    public void iteratorNext() {
        IteratorObject itr = (IteratorObject) thread.pop();
        thread.push(itr);
        thread.push(itr.next());
    }

    @Override
    public void enterTry(byte b1, byte b2) {
        thread.topVirtualFrame().enterUnsafeSpot(Conversion.from2Bytes(b1, b2));
    }

    @Override
    public void leaveTry() {
        thread.topVirtualFrame().leaveUnsafeSpot();
    }

    @Override
    public void throwError() {
        TObject errorMessage = thread.pop();
        thread.reportRuntimeError(errorMessage);
    }

    @Override
    public void callInplace(byte argCount) {

        Callable called = checkCall(thread.pop());
        if (called == null) return;

        List<TObject> args = popInOrder(argCount);
        TObject res = called.call(thread, args);
        if (res != null && thread.frameStack.size() > thread.frameStackExitThreshold)
            thread.push(res);
    }

    @Override
    public void callMapped(byte argCount) {
        Callable called = checkCall(thread.pop());
        if (called == null) return;

        List<String> names = new ArrayList<>(argCount);
        List<TObject> values = new ArrayList<>(argCount);

        for (TObject argument : popInOrder(argCount)) {
            Argument arg = (Argument) argument;
            names.add(arg.getValue().getFirst());
            values.add(arg.getValue().getSecond());
        }

        TObject res = called.call(thread, names, values);
        if (res != null && thread.frameStack.size() > thread.frameStackExitThreshold)
            thread.push(res);
    }

    @Override
    public void toInplaceArgument() {
        TObject value = thread.pop();
        Argument arg = new Argument(null, value);
        thread.push(arg);
    }

    @Override
    public void toMappedArgument(byte b1, byte b2) {
        TObject value = thread.pop();
        String name = getUtf8Constant(b1, b2);
        Argument arg = new Argument(name, value);
        thread.push(arg);
    }

    private Callable checkCall(TObject candidate){

        if (isStackOverflowError())
            return null;

        if (!(candidate instanceof Callable c)) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.notCallable(candidate));
            return null;
        }

        return c;
    }

    private boolean isStackOverflowError(){
        if (thread.frameStack.size() + thread.shadowFrameCount() >= 30_000){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.stackOverflowError());
            return true;
        }
        return false;
    }

    @Override
    public void returnFunction() {
        TObject returnValue = thread.pop();
        Frame returned = thread.frameStack.remove();
        thread.returnValue = returnValue;
        if (thread.frameStack.size() <= thread.frameStackExitThreshold) return;
        if (returned instanceof VirtualFrame frame && frame.discardsResult) return;
        thread.push(returnValue);
    }

    @Override
    public void callSuper(byte argCount) {
        TObject frameOwner = thread.getFrame().getOwner();

        if (frameOwner instanceof NativeClassType.Pending pending) {
            // the constructor of a native class calls the native constructor: it creates the instance
            List<TObject> args = popInOrder(argCount);
            NativeObject object = pending.type().construct(thread, args);
            if (object == null) return;
            ((VirtualFrame) thread.getFrame()).replaceOwner(object);
            return;
        }

        VirtualObject owner = (VirtualObject) frameOwner;

        VirtualType type = owner.getType();
        Type superType = type.getSuperType();

        Function constructor = superType.getConstructor().dup();
        if (superType instanceof NativeClassType nativeSuperType)
            constructor.setOwner(new NativeClassType.Pending(nativeSuperType));
        else
            constructor.setOwner(owner.getSuper());

        List<TObject> args = popInOrder(argCount);

        TObject superObject = call(constructor, args);
        if (superObject != null) {
            owner.superObject = superObject;
            if (superObject instanceof VirtualObject superVObj) {
                superVObj.subObject = owner;
            }
            else if (superObject instanceof NativeObject nativeSuper) {
                NativeClassType.linkSubObject(nativeSuper, owner);
            }
        }
    }

    @Override
    public void importModule(byte b1, byte b2) {
        // 'import a.b.c': the longest prefix that is a module (a.b.c, a.b or a), the rest are
        // members of it (e.g. 'import threading.Thread', 'import regex.foo')
        String[] chain = getUtf8Constant(b1, b2).split("[.]");
        File[] rootPaths = thread.getVM().getRootPaths();
        ModuleLoader loader = thread.getVM().getSharedModuleLoader();
        for (int length = chain.length; length >= 1; length--) {
            Module loadedModule;
            try {
                loadedModule = loader.loadModule(rootPaths, Arrays.copyOf(chain, length));
            }
            catch (ModuleNotFoundException ex) {
                continue;
            }
            catch (ModuleLoadingException ex) {
                thread.reportRuntimeError(ex.getMessage());
                return;
            }
            if (!loadedModule.isEvaluated()){
                loadedModule.setEvaluated();
                TObject returnValue = thread.call(loadedModule.getEntryPoint(), List.of());
                if (returnValue == null || thread.frameStack.isEmpty())
                    // error occurred
                    return;
            }
            TObject value = loadedModule;
            for (int i = length; i < chain.length; i++) {
                Member member = requireMember(value, chain[i], TNIUtils.searchMember(value, chain[i], Visibility.PUBLIC), Visibility.PUBLIC);
                if (member == null) return;
                value = member.get();
            }
            thread.push(value);
            return;
        }
        thread.reportRuntimeError(InternalRuntimeErrorMessages.canNotFindModule(chain.length == 1 ? chain[0] : String.join(".", chain)));
    }

    @Override
    public void useMembers() {
        TObject used = thread.pop();

        for (Member member : used.getMembers()){
            storeMember(member.getName(), member.get());
        }
    }

    @Override
    public void use(byte b1, byte b2) {
        String name = getUtf8Constant(b1, b2);
        TObject value = thread.pop();
        storeMember(name, value);
    }

    /**
     * The names imported by use directives on the top level of a module: they are visible
     * in the whole module, also in its functions (as in the reference implementation).
     */
    private static final Map<com.tscript.runtime.stroage.Module, Map<String, TObject>> moduleNames =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Incremented whenever a name is added to the names of a module (a use directive on the top
     * level of a module). Compiled code that resolved a name lookup (LOAD_NAME) while tracing
     * checks that this did not change: the lookup might find another entity otherwise. Names
     * added to the names of a frame are checked by the compiled code itself (see
     * {@link com.tscript.runtime.jit.comp.emit.jbc.JBCUtils#nameBindingsHold}).
     */
    private static volatile int nameBindingsVersion = 0;

    public static int nameBindingsVersion() {
        return nameBindingsVersion;
    }

    public static TObject loadModuleName(com.tscript.runtime.stroage.Module module, String name) {
        Map<String, TObject> names = moduleNames.get(module);
        if (names == null) return null;
        synchronized (names) {
            return names.get(name);
        }
    }

    private void storeMember(String name, TObject value){
        VirtualFrame frame = thread.topVirtualFrame();
        if ("__main__".equals(frame.getName())) {
            Map<String, TObject> names = moduleNames.computeIfAbsent(frame.getModule(), m -> new HashMap<>());
            synchronized (names) {
                TObject existing = names.get(name);
                if (existing != null && existing != value) {
                    thread.reportRuntimeError(InternalRuntimeErrorMessages.nameAlreadyExists(name));
                    return;
                }
                if (existing == null) {
                    names.put(name, value);
                    nameBindingsVersion++;
                }
            }
            return;
        }
        boolean success = frame.storeName(name, value);
        if (!success && frame.loadName(name) != value){
            // using the same entity twice is tolerated, as in the reference implementation
            thread.reportRuntimeError(InternalRuntimeErrorMessages.nameAlreadyExists(name));
        }
    }

    @Override
    public void loadName(byte b1, byte b2) {
        String name = getUtf8Constant(b1, b2);
        VirtualFrame frame = thread.topVirtualFrame();
        TObject value = lookupName(frame.names, frame.getModule(), frame.getOwner(), name);
        if (value == null) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.canNotFind(name));
            return;
        }
        thread.push(value);
    }

    /**
     * Resolves a name that is looked up at runtime (LOAD_NAME). The first hit wins:
     * <ol>
     *     <li>the names of the frame (imported by use directives in the function)</li>
     *     <li>the names of the module (imported by use directives on the top level)</li>
     *     <li>the members of the owner of the function, then the (protected or public) members of
     *     its super objects</li>
     *     <li>the members of the module</li>
     *     <li>the builtins</li>
     * </ol>
     * @param frameNames the names of the frame, null if it has none
     * @return the value or null if the name can not be found
     */
    public static TObject lookupName(Map<String, TObject> frameNames, com.tscript.runtime.stroage.Module module,
                                     TObject owner, String name) {
        TObject value = frameNames != null ? frameNames.get(name) : null;
        if (value == null) value = loadModuleName(module, name);
        if (value != null) return value;

        if (owner != null){
            TObject curr = owner;
            Member found = curr.loadMember(name);
            if (found != null){
                return found.get();
            }
            while (curr != null){
                TObject superObj = curr.getSuper();
                Member member = TNIUtils.searchMember(superObj, name, Visibility.PROTECTED);
                if (member != null && member.getVisibility().ordinal() <= Visibility.PROTECTED.ordinal()){
                    return member.get();
                }
                curr = curr.getSuper();
            }
        }

        Member member = module.loadMember(name);
        if (member != null){
            return member.get();
        }

        int builtinIndex = Builtins.indexOf(name);
        if (builtinIndex != -1){
            return Builtins.load(builtinIndex);
        }
        return null;
    }

    @Override
    public void setOwner() {
        TObject candidate = thread.pop();
        if (!(candidate instanceof Function func)){
            thread.reportRuntimeError(InternalRuntimeErrorMessages.typeExpected("Function", candidate.getType().getName()));
            return;
        }

        TObject owner = thread.pop();
        func.setOwner(owner);
        thread.push(func);
    }

    @Override
    public void pushObject() {
        thread.push(completeObject(thread.getFrame().getOwner()));
    }

    /**
     * The complete object of a part of an object: instances of classes that extend other classes
     * consist of one object per class (see {@link VirtualType#newInstance()}), 'this' always
     * refers to the object of the most derived class.
     */
    public static TObject completeObject(TObject object) {
        while (true) {
            TObject sub = object instanceof VirtualObject v ? v.subObject
                    : object instanceof NativeObject n ? n.nativeMembers().getSubObject() : null;
            if (sub == null) return object;
            object = sub;
        }
    }

    @Override
    public void dup() {
        TObject top = thread.pop();
        thread.push(top);
        thread.push(top);
    }

    @Override
    public void dup2() {
        TObject top = thread.pop();
        TObject below = thread.pop();
        thread.push(below);
        thread.push(top);
        thread.push(below);
        thread.push(top);
    }

    @Override
    public void rot(byte depth) {
        VirtualFrame frame = thread.topVirtualFrame();
        TObject[] stack = frame.stack;
        int top = frame.sp - 1;
        TObject moved = stack[top - depth];
        System.arraycopy(stack, top - depth + 1, stack, top - depth, depth);
        stack[top] = moved;
    }

    @Override
    public void extend(byte b1, byte b2, byte flags) {
        TObject what = thread.pop();
        TObject top = thread.pop();

        String memberName = getUtf8Constant(b1, b2);
        Visibility visibility = (flags & 1) != 0 ? Visibility.PUBLIC
                : (flags & 2) != 0 ? Visibility.PROTECTED
                : Visibility.PRIVATE;
        boolean mutable = (flags & 8) != 0;
        Member member = Member.of(visibility, mutable, memberName, what);

        try {
            top.addMember(member);
        }
        catch (UnsupportedOperationException ex){
            thread.reportRuntimeError("can not extend " + top.getType().getDisplayName());
        }
        catch (IllegalStateException ex){
            thread.reportRuntimeError(ex.getMessage());
        }
    }

    private Member loadMemberFromExternal(TObject lookedUp, byte b1, byte b2) {
        String memberName = getUtf8Constant(b1, b2);
        Member member = TNIUtils.searchMember(lookedUp, memberName, Visibility.PUBLIC);
        return requireMember(lookedUp, memberName, member, Visibility.PUBLIC);
    }


    private Member loadMemberFromSuper(TObject subObject, byte b1, byte b2){
        TObject superObj = subObject.getSuper();
        String memberName = getUtf8Constant(b1, b2);
        Member member = TNIUtils.searchMember(superObj, memberName, Visibility.PROTECTED);
        return requireMember(superObj, memberName, member, Visibility.PROTECTED);
    }


    private Member requireMember(TObject accessed, String name, Member member, Visibility minimumVisibility){

        if (member == null) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.noSuchMember(accessed, name));
            return null;
        }

        if (member.getVisibility().ordinal() > minimumVisibility.ordinal()) {
            thread.reportRuntimeError(InternalRuntimeErrorMessages.invalidAccessVisibility(name, member.getVisibility()));
            return null;
        }

        return member;
    }


    private String getUtf8Constant(byte b1, byte b2){
        Module module = thread.topVirtualFrame().getModule();
        Pool pool = module.getPool();
        return pool.loadName(b1, b2);
    }

}
