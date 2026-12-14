package com.tscript.runtime.core;

import com.tscript.runtime.stroage.Module;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.utils.Conversion;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class TThread extends Thread implements Environment, NativeObject {

    /**
     * The type of threads that are not (yet) instances of the native class {@code Thread} of
     * the tdk (threading.tscript): the main thread before {@code Thread.currentThread()} was called.
     */
    public static final Type TYPE = Type.newBuilder("Thread")
            .setAbstract(true)
            .setConstructor(((env, params) -> {
                throw new AbstractMethodError();
            }))
            .build();

    private final TscriptVM vm;

    private final Callable baseFunction;
    private final List<TObject> arguments;

    public final ArrayDeque<Frame> frameStack = new ArrayDeque<>();
    private volatile Interpreter interpreter;
    private volatile boolean halt = false;

    protected volatile boolean running = true;

    protected TObject returnValue;
    protected int frameStackExitThreshold = 0;

    /**
     * A thread is an instance of the native class {@code Thread} of the tdk (threading.tscript),
     * see {@link com.tscript.runtime.tni.natfuncs.std.threading.ThreadClass}.
     */
    private final Members members = new Members();

    public TThread(TscriptVM vm, Callable callable, List<TObject> args, Function<TThread, Interpreter> interpreterSupplier) {
        this.vm = vm;
        this.baseFunction = callable;
        this.arguments = args;

        interpreter = interpreterSupplier.apply(this);

        members.defineMethod(new NameMethod());
        members.defineMethod(new IdMethod());
        members.defineMethod(new StartMethod());
        members.defineMethod(new StopMethod());
        members.defineMethod(new JoinMethod());
        members.defineMethod(new IsAliveMethod());
    }

    @Override
    public Members nativeMembers() {
        return members;
    }

    @Override
    public String getDisplayName() {
        // the main thread of the VM runs on the Java thread that started the VM
        if (vm.getMainThread() == this)
            return "Main-Thread";
        return getName();
    }

    @Override
    public void run() {
        begin();
    }

    public boolean isRunning() {
        return running;
    }

    protected void begin() {
        try {
            invokeFromUnknownContext(baseFunction, arguments);
        }
        catch (Exception e){
            String s = "An Internal Error occurred";
            if (!frameStack.isEmpty()){

                Frame frame = getFrame();

                if (frame.getMetadata().isVirtual()) {
                    VirtualFrame vframe = (VirtualFrame) frame;
                    s += " near line " + Module.lineOf(vframe.line());
                    s += " in module: " + vframe.getModule().getCanonicalPath();
                    String included = vframe.getModule().includedFileOf(vframe.line());
                    if (included != null) s += " (file: " + included + ")";
                }
                else {
                    s += "in native imageKey";
                }

            }
            else {
                System.out.println(" (frame is empty)");
            }
            System.err.println(s);
            e.printStackTrace(System.err);
        }
        vm.removeThread(getId());
    }

    private TObject invokeFromUnknownContext(Callable callable, List<TObject> args) {
        int prev = frameStackExitThreshold;
        frameStackExitThreshold = frameStack.size();
        TObject result;

        if (callable.isVirtual()){
            callable.call(this, args);
            startExecutionCycle();
            result = returnValue;
        }
        else {
            result = callable.call(this, args);
        }

        frameStackExitThreshold = prev;
        returnValue = result;
        return result;
    }

    /**
     * Pushes the given frame and runs it (and all frames it calls) to completion.
     * Used to continue execution in the interpreter after compiled code deoptimized.
     * @return the return value of the frame. Only valid if the frame stack has its original size afterwards
     */
    public TObject runFrame(VirtualFrame frame) {
        return runFrames(frame);
    }

    /**
     * Pushes the given frames (callers first) and runs them to completion.
     * @return the return value of the first (outermost) frame. Only valid if the frame stack has
     * its original size afterwards
     */
    public TObject runFrames(VirtualFrame... frames) {
        int prev = frameStackExitThreshold;
        frameStackExitThreshold = frameStack.size();
        for (VirtualFrame frame : frames) frameStack.push(frame);
        startExecutionCycle();
        frameStackExitThreshold = prev;
        return returnValue;
    }

    /**
     * The current nesting depth of native images (compiled code) running on this thread.
     */
    public int jitDepth = 0;

    /*
     * Shadow frames: compiled code of a function runs without an interpreter frame. While it
     * calls out (e.g. into another function), it registers a shadow frame, so that error
     * messages still list the compiled function. A shadow frame sits logically on top of the
     * first `depth` frames of the frame stack.
     */
    private VirtualFunction.VirtualMetadata[] shadowMetadata = new VirtualFunction.VirtualMetadata[16];
    private int[] shadowLines = new int[16];
    private int[] shadowDepths = new int[16];
    private int shadowSize = 0;

    /**
     * Registers a shadow frame for compiled code of the given function.
     * @return a mark to pass to {@link #popShadowFrames(int)}
     */
    public int pushShadowFrame(VirtualFunction.VirtualMetadata metadata, int line) {
        int mark = shadowSize;
        if (shadowSize == shadowMetadata.length) {
            shadowMetadata = Arrays.copyOf(shadowMetadata, shadowSize * 2);
            shadowLines = Arrays.copyOf(shadowLines, shadowSize * 2);
            shadowDepths = Arrays.copyOf(shadowDepths, shadowSize * 2);
        }
        shadowMetadata[shadowSize] = metadata;
        shadowLines[shadowSize] = line;
        shadowDepths[shadowSize] = frameStack.size();
        shadowSize++;
        return mark;
    }

    public int shadowFrameCount() {
        return shadowSize;
    }

    public void popShadowFrames(int mark) {
        while (shadowSize > mark) {
            shadowMetadata[--shadowSize] = null;
        }
    }

    private void appendShadowFrames(StringBuilder errorLog, int depth) {
        while (shadowSize > 0 && shadowDepths[shadowSize - 1] >= depth) {
            VirtualFunction.VirtualMetadata metadata = shadowMetadata[--shadowSize];
            shadowMetadata[shadowSize] = null;
            errorLog.append("\tin ").append(metadata.name()).append(" ");
            appendLocation(errorLog, metadata.module(), shadowLines[shadowSize]);
            errorLog.append("\n");
        }
    }

    /**
     * Appends {@code (line: 3; module: utils)}, and {@code ; file: <path>} if the line is in a
     * file included by the module's source.
     */
    private static void appendLocation(StringBuilder log, Module module, int encodedLine) {
        log.append("(line: ").append(Module.lineOf(encodedLine)).append("; ");
        log.append("module: ").append(module.getCanonicalPath());
        String included = module.includedFileOf(encodedLine);
        if (included != null) log.append("; file: ").append(included);
        log.append(")");
    }

    private void discardShadowFrames(int depth) {
        while (shadowSize > 0 && shadowDepths[shadowSize - 1] >= depth) {
            shadowMetadata[--shadowSize] = null;
        }
    }

    private void startExecutionCycle(){
        while (running && frameStack.size() > frameStackExitThreshold){
            if (halt) performHalt();
            byte[] instruction = topVirtualFrame().fetch();
            decodeAndExecute(instruction);
        }
    }

    public void halt() {
        halt = true;
    }

    public void checkHalt(){
        if (!halt) return;
        if (this == Thread.currentThread()) return;
        performHalt();
    }

    private synchronized void performHalt(){
        try {
            // release() may come before this thread waits: check the flag, not the notification
            while (halt) wait();
        }catch (InterruptedException e){
            throw new RuntimeException(e);
        }
    }

    public synchronized void release(){
        halt = false;
        this.notify();
    }

    private void decodeAndExecute(byte[] instruction){
        Opcode opcode = Opcode.of(instruction[0]);
        switch (opcode){
            case PUSH_NULL -> interpreter.pushNull();
            case PUSH_INT -> interpreter.pushInt(instruction[1]);
            case PUSH_BOOL -> interpreter.pushBool(instruction[1]);
            case LOAD_CONST -> interpreter.loadConst(instruction[1], instruction[2]);
            case PUSH_THIS -> interpreter.pushThis();
            case LOAD_NATIVE -> interpreter.loadNative(instruction[1], instruction[2]);
            case LOAD_VIRTUAL -> interpreter.loadVirtual(instruction[1], instruction[2]);
            case LOAD_BUILTIN -> interpreter.loadBuiltin(instruction[1], instruction[2]);
            case SET_OWNER -> interpreter.setOwner();
            case LOAD_TYPE -> interpreter.loadType(instruction[1], instruction[2]);
            case BUILD_TYPE -> interpreter.buildType(instruction[1], instruction[2]);
            case POP -> interpreter.pop();
            case NEW_LINE -> interpreter.newLine(Conversion.fromBytes(instruction[1], instruction[2], instruction[3], instruction[4]));
            case LOAD_GLOBAL -> interpreter.loadGlobal(Conversion.from2Bytes(instruction[1], instruction[2]));
            case STORE_GLOBAL -> interpreter.storeGlobal(Conversion.from2Bytes(instruction[1], instruction[2]));
            case LOAD_LOCAL -> interpreter.loadLocal(instruction[1]);
            case STORE_LOCAL -> interpreter.storeLocal(instruction[1]);
            case LOAD_EXTERNAL -> interpreter.loadExternal(instruction[1], instruction[2]);
            case STORE_EXTERNAL -> interpreter.storeExternal(instruction[1], instruction[2]);
            case LOAD_INTERNAL -> interpreter.loadInternal(instruction[1], instruction[2]);
            case STORE_INTERNAL -> interpreter.storeInternal(instruction[1], instruction[2]);
            case LOAD_SUPER -> interpreter.loadSuper(instruction[1], instruction[2]);
            case STORE_SUPER -> interpreter.storeSuper(instruction[1], instruction[2]);
            case LOAD_STATIC -> interpreter.loadStatic(instruction[1], instruction[2]);
            case STORE_STATIC -> interpreter.storeStatic(instruction[1], instruction[2]);
            case CONTAINER_READ -> interpreter.containerRead();
            case CONTAINER_WRITE -> interpreter.containerWrite();
            case DISPATCH_INTERNAL -> interpreter.dispatchInternal(instruction[1], instruction[2]);
            case ADD, SUB, MUL, DIV, IDIV, MOD, POW,
                 AND, OR, XOR,
                 LT, GT, LEQ, GEQ,
                 SHL, SHR, USHR -> interpreter.binaryOperation(opcode);
            case EQUALS -> interpreter.equals(true);
            case NOT_EQUALS -> interpreter.equals(false);
            case NOT -> interpreter.not();
            case NEG -> interpreter.negate();
            case POS -> interpreter.posivate();
            case GET_TYPE -> interpreter.getType();
            case MAKE_ARRAY -> interpreter.makeArray(Conversion.from2Bytes(instruction[1], instruction[2]));
            case MAKE_DICT -> interpreter.makeDict(Conversion.from2Bytes(instruction[1], instruction[2]));
            case MAKE_RANGE -> interpreter.makeRange();
            case GOTO -> interpreter.jumpTo(instruction[1], instruction[2]);
            case BRANCH_IF_TRUE -> interpreter.branch(instruction[1], instruction[2], true);
            case BRANCH_IF_FALSE -> interpreter.branch(instruction[1], instruction[2], false);
            case GET_ITR -> interpreter.getIterator();
            case BRANCH_ITR -> interpreter.branchIterator(instruction[1], instruction[2]);
            case ITR_NEXT -> interpreter.iteratorNext();
            case ENTER_TRY -> interpreter.enterTry(instruction[1], instruction[2]);
            case LEAVE_TRY -> interpreter.leaveTry();
            case THROW -> interpreter.throwError();
            case CALL_INPLACE -> interpreter.callInplace(instruction[1]);
            case CALL_MAPPED -> interpreter.callMapped(instruction[1]);
            case TO_INP_ARG -> interpreter.toInplaceArgument();
            case TO_MAP_ARG -> interpreter.toMappedArgument(instruction[1], instruction[2]);
            case RETURN -> interpreter.returnFunction();
            case CALL_SUPER -> interpreter.callSuper(instruction[1]);
            case IMPORT -> interpreter.importModule(instruction[1], instruction[2]);
            case CHECK_USED -> interpreter.checkUsed(instruction[1], instruction[2], instruction[3]);
            case LOAD_NAME -> interpreter.loadName(instruction[1], instruction[2]);
            case DUP -> interpreter.dup();
            case DUP2 -> interpreter.dup2();
            case ROT -> interpreter.rot(instruction[1]);
            case PUSH_OBJECT -> interpreter.pushObject();
            case EXTEND -> interpreter.extend(instruction[1], instruction[2], instruction[3]);
            default -> throw new ExecutionException("unsupported opcode: " + opcode);
        }
    }

    public void setInterpreter(Interpreter interpreter) {
        this.interpreter = interpreter;
    }

    public Interpreter getInterpreter() {
        return interpreter;
    }

    protected void push(TObject object){
        topVirtualFrame().push(object);
    }

    protected TObject pop(){
        return topVirtualFrame().pop();
    }

    public Frame getFrame(){
        return frameStack.element();
    }

    /**
     * Reports a Tscript error: unwinds the frame stack up to the innermost frame inside a
     * {@code try} block, which continues with its {@code catch} block. If no frame catches
     * the error, it is printed with a stack trace and the thread ends.
     * <p>
     * Natives report errors while their own frame is still on top of the stack: it is
     * discarded like any other frame.
     */
    public void reportRuntimeError(TObject object) {
        boolean caught = false;
        for (Frame frame : frameStack) {
            if (catches(frame)) {
                caught = true;
                break;
            }
        }

        StringBuilder errorLog = null;
        if (!caught) {
            interpreter.onUncaughtError(object);
            String msg = TNIUtils.toString(this, object);
            if (msg == null) return;
            errorLog = new StringBuilder("error in ").append(getDisplayName()).append(": ").append(msg).append('\n');
        }

        while (!frameStack.isEmpty() && !catches(getFrame())) {
            if (errorLog == null) {
                discardShadowFrames(frameStack.size());
                frameStack.remove();
                continue;
            }
            appendShadowFrames(errorLog, frameStack.size());
            Frame frame = frameStack.remove();
            errorLog.append("\tin ").append(frame.getMetadata().name());
            if (frame instanceof VirtualFrame vframe) {
                errorLog.append(" ");
                appendLocation(errorLog, vframe.getModule(), vframe.line());
            }
            else {
                errorLog.append(" (native)");
            }
            errorLog.append('\n');
        }

        if (frameStack.isEmpty()) {
            if (errorLog != null) appendShadowFrames(errorLog, 0);
            vm.getErr().println(errorLog);
            vm.reportUncaughtError();
            running = false;
            return;
        }

        discardShadowFrames(frameStack.size());
        VirtualFrame vframe = topVirtualFrame();
        vframe.escapeError();
        vframe.push(object);
    }

    private static boolean catches(Frame frame) {
        return frame instanceof VirtualFrame vframe && vframe.inUnsafeSpot();
    }

    @Override
    public TThread getCurrentThread() {
        return this;
    }

    @Override
    public TObject call(Callable called, List<TObject> arguments) {
        return interpreter.call(called, arguments);
    }

    protected TObject call0(Callable called, List<TObject> arguments) {
        return invokeFromUnknownContext(called, arguments);
    }

    public TscriptVM getVM() {
        return vm;
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean isMainThread(){
        return Thread.currentThread().getName().equals("main");
    }

    @Override
    public Type getType() {
        Type type = members.getType();
        return type != null ? type : TYPE;
    }

    public VirtualFrame topVirtualFrame() {
        return (VirtualFrame) getFrame();
    }

    /** The innermost Tscript frame (natives may be above it), or {@code null}. */
    public VirtualFrame topVirtualFrameOrNull() {
        for (Frame frame : frameStack) {
            if (frame instanceof VirtualFrame vframe) return vframe;
        }
        return null;
    }


    private class NameMethod extends NativeFunction {

        NameMethod() {
        }

        @Override
        public String getName() {
            return "name";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return new TString(TThread.this.getDisplayName());
        }
    }

    private class IdMethod extends NativeFunction {

        IdMethod() {
        }

        @Override
        public String getName() {
            return "id";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return new TReal((double)TThread.this.getId());
        }
    }

    private class StartMethod extends NativeFunction {

        StartMethod() {
        }

        @Override
        public String getName() {
            return "start";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            TThread.this.start();
            return Null.INSTANCE;
        }
    }


    private class StopMethod extends NativeFunction {

        StopMethod() {
        }

        @Override
        public String getName() {
            return "stop";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            TThread.this.running = false;
            return Null.INSTANCE;
        }
    }

    /** {@code join(timeout = null)}: waits until the thread ended (at most timeout ms); whether it ended. */
    private class JoinMethod extends NativeFunction {

        JoinMethod() {
        }

        @Override
        public String getName() {
            return "join";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            if (env.getCurrentThread() == TThread.this) {
                env.reportRuntimeError("a thread can not join itself");
                return null;
            }
            long timeout = 0;
            if (!arguments.isEmpty()) {
                TObject arg = arguments.get(0);
                if (arg instanceof TInteger i) timeout = i.getValue();
                else if (arg instanceof TReal r) timeout = r.getValue().longValue();
                else if (arg != Null.INSTANCE) {
                    env.reportRuntimeError("Integer or Real expected for timeout; got " + arg.getType().getDisplayName());
                    return null;
                }
                if (timeout <= 0 && arg != Null.INSTANCE) return TBoolean.of(!TThread.this.isAlive());
            }
            try {
                if (timeout > 0) TThread.this.join(timeout);
                else TThread.this.join();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return TBoolean.of(!TThread.this.isAlive());
        }
    }

    /** {@code isAlive()}: whether the thread was started and has not ended yet. */
    private class IsAliveMethod extends NativeFunction {

        IsAliveMethod() {
        }

        @Override
        public String getName() {
            return "isAlive";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return TBoolean.of(TThread.this.isAlive());
        }
    }
}
