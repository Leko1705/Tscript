package com.tscript.runtime.jit.tracing;

import com.tscript.runtime.core.*;
import com.tscript.runtime.jit.ParseProcess;
import com.tscript.runtime.jit.SourceSite;
import com.tscript.runtime.jit.caching.ObjectCache;
import com.tscript.runtime.jit.comp.ir.*;
import com.tscript.runtime.jit.comp.ir.nodes.*;
import com.tscript.runtime.jit.comp.ir.types.*;
import com.tscript.runtime.stroage.Pool;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;
import com.tscript.runtime.utils.Conversion;

import java.util.*;

/**
 * Records the execution of the interpreter into a {@link Graph} (a trace).
 * <p>
 * The tracer decorates the interpreter: every instruction is first recorded and then executed
 * by the underlying interpreter. Only the instructions of the traced frame are recorded;
 * calls are recorded as {@link Call} nodes and the called functions are executed without
 * recording them.
 * <p>
 * There are two kinds of traces:
 * <ul>
 *     <li><b>function traces</b> start at the first instruction of a function and end at its
 *     return. A self tail call ({@code return f(...)} inside {@code f}) is turned into a loop:
 *     the function entry is a loop header whose phis are the parameters. Other (recursive) calls
 *     stay calls.</li>
 *     <li><b>loop traces</b> start at the header of a hot loop and end when execution jumps back
 *     to the header.</li>
 * </ul>
 * Whenever execution passes a loop header, a {@link LoopHeadNode} is opened and phis are created
 * eagerly for every local variable and stack slot. When execution jumps back to an open header,
 * the loop is closed (the second input of every phi is set to the value at the end of the body)
 * and the trace is complete. Headers that are never jumped back to are degenerate and their
 * phis collapse to their entry values ({@link Graph#finish()}).
 * <p>
 * Every speculation (taken branch direction, operand types, ...) is protected by a guard that
 * captures the interpreter state before the current instruction. If the guard fails at runtime,
 * the interpreter re-executes that instruction.
 */
public class Tracer extends InterpreterDecorator {

    private enum Kind { FUNCTION, LOOP, SIDE }

    private record State(FrameState frameState, List<IRValue> values) {}

    private record PendingCall(IRValue call, int expectedIp, int expectedSp) {}

    /**
     * The state of a calling frame while code of a called function is inlined.
     */
    private record CallerFrame(VirtualFrame frame, VirtualFunction.VirtualMetadata metadata,
                               Set<Integer> loopHeaders, Map<Integer, IRValue> locals, List<IRValue> stack,
                               int line, int resumeIp, IRValue owner, boolean discardResult) {}

    private static final class OpenLoop {
        final LoopHeadNode loop;
        final int ip;
        final int stackSize;
        final Map<Integer, Phi> localPhis = new HashMap<>();
        final List<Phi> stackPhis = new ArrayList<>();
        final int firstGuard;

        OpenLoop(LoopHeadNode loop, int ip, int stackSize, int firstGuard) {
            this.loop = loop;
            this.ip = ip;
            this.stackSize = stackSize;
            this.firstGuard = firstGuard;
        }
    }

    private final Interpreter restore;
    private final ParseProcess process;
    private final Graph graph;
    private final Graph.Builder builder;
    private final Kind kind;
    private final int anchorIp;
    private final int traceDepth;
    private final int lengthLimit;
    private final boolean peelLoops;
    private final boolean allowReturn;
    /** the exit a side trace starts at, null for other traces */
    private final DeoptInfo sideExit;

    private boolean started = false;
    private boolean finished = false;

    private VirtualFrame frame;
    private VirtualFunction.VirtualMetadata metadata;
    private Set<Integer> loopHeaders;

    /** current values of the local variables of the current frame (only defined ones) */
    private Map<Integer, IRValue> locals = new HashMap<>();
    /** current values of the operand stack of the current frame (bottom first) */
    private List<IRValue> stack = new ArrayList<>();
    /** the owner of the current frame if it is the frame of an inlined function, null otherwise */
    private IRValue owner = null;
    /** the frames calling the inlined function of the current frame (innermost first) */
    private final Deque<CallerFrame> callers = new ArrayDeque<>();
    /** type narrowed versions of values established by type guards */
    private final Map<IRValue, Pi> narrowed = new HashMap<>();

    private final Map<Integer, OpenLoop> openLoops = new HashMap<>();
    /** loop headers whose first iteration is recorded before the loop (peeling), with the number of branch guards at that point */
    private final Map<Integer, Integer> peeledHeaders = new HashMap<>();
    private OpenLoop entryLoop = null;

    /** recorded branch guards and the address execution would continue at if they fail */
    private final List<GuardBool> branchGuards = new ArrayList<>();
    private final List<Integer> branchAlternatives = new ArrayList<>();

    private PendingCall pendingCall = null;
    private int line = -1;
    private int ip;
    private int recorded = 0;


    private Tracer(Interpreter interpreter, Interpreter restore, ParseProcess process, Kind kind, int anchorIp,
                   int traceDepth, boolean allowReturn, DeoptInfo sideExit) {
        super(interpreter);
        this.restore = restore;
        this.process = process;
        this.graph = process.getGraph();
        this.builder = graph.builder();
        this.kind = kind;
        this.anchorIp = anchorIp;
        this.traceDepth = traceDepth;
        this.lengthLimit = process.getCompiler().getConfiguration().traceLengthLimit();
        this.allowReturn = allowReturn;
        this.sideExit = sideExit;
        this.peelLoops = switch (process.getCompiler().getConfiguration().peelLoops()) {
            case ALL -> true;
            case LOOP_TRACES -> kind == Kind.LOOP;
            case NONE -> false;
        };
    }

    static Tracer forFunction(Interpreter interpreter, Interpreter restore, ParseProcess process, int traceDepth) {
        return new Tracer(interpreter, restore, process, Kind.FUNCTION, 0, traceDepth, true, null);
    }

    static Tracer forLoop(Interpreter interpreter, Interpreter restore, ParseProcess process, int headerIp, int traceDepth) {
        return new Tracer(interpreter, restore, process, Kind.LOOP, headerIp, traceDepth, false, null);
    }

    /**
     * Creates a tracer for a side trace: a trace that starts where another trace was left at a
     * guard and that continues until the function returns (only if {@code allowReturn}) or until
     * execution jumps back to a loop header.
     */
    static Tracer forSide(Interpreter interpreter, Interpreter restore, ParseProcess process, DeoptInfo exit,
                          int traceDepth, boolean allowReturn) {
        return new Tracer(interpreter, restore, process, Kind.SIDE, exit.state().ip(), traceDepth, allowReturn, exit);
    }


    /* ------------------------------------------------------------------ */
    /*  recording infrastructure                                          */
    /* ------------------------------------------------------------------ */

    /**
     * Must be called at the beginning of every instruction.
     * @return true if the current instruction belongs to the traced frame and has to be recorded
     */
    private boolean record() {
        if (finished) return false;

        TThread thread = getCurrentThread();
        int depth = thread.frameStack.size();
        int expectedDepth = traceDepth + callers.size();

        if (!thread.isRunning() || depth < expectedDepth) {
            abort("the traced frame was left unexpectedly");
            return false;
        }
        if (depth > expectedDepth) {
            // inside a called function
            return false;
        }

        if (!(thread.getFrame() instanceof VirtualFrame top)) {
            abort("unexpected native frame");
            return false;
        }
        if (!started) {
            start(top);
            if (finished) return false;
        }
        else if (frame == null) {
            // the first instruction of an inlined function
            if (top.getMetadata() != metadata || top.ip != 1) {
                abort("unexpected frame of inlined function");
                return false;
            }
            frame = top;
        }
        else if (top != frame) {
            abort("unexpected frame");
            return false;
        }

        ip = frame.ip - 1;

        if (pendingCall != null) {
            if (ip != pendingCall.expectedIp || frame.sp != pendingCall.expectedSp) {
                abort("call did not return regularly");
                return false;
            }
            stack.add(pendingCall.call);
            pendingCall = null;
        }

        if (++recorded > lengthLimit) {
            abort("trace too long");
            return false;
        }

        if (loopHeaders.contains(ip) && !openLoops.containsKey(ip)) {
            if (peelLoops && callers.isEmpty() && !peeledHeaders.containsKey(ip)) {
                // record the first iteration before the loop: the loop then starts with the values of
                // the second iteration (more precise types) and guards of loop invariant values are
                // only checked in the first iteration
                peeledHeaders.put(ip, branchGuards.size());
            }
            else {
                openLoop(ip);
            }
        }

        return true;
    }

    private void start(VirtualFrame top) {
        started = true;
        frame = top;
        metadata = top.getMetadata();
        loopHeaders = LoopAnalysis.loopHeaders(metadata);
        ip = top.ip - 1;
        setLine(top.line());

        if (top.inUnsafeSpot()) {
            abort("can not trace inside a try block");
            return;
        }

        if (kind == Kind.FUNCTION) {
            if (ip != 0) {
                abort("function trace does not start at the function entry");
                return;
            }
            // the arguments are on the stack, the first argument on top
            for (int i = 0; i < top.sp; i++) {
                int paramIndex = top.sp - 1 - i;
                IRType type = IRType.from(top.stack[i], false);
                stack.add(builder.parameter(paramIndex, type));
            }
            // the function entry is a loop header for self tail calls
            entryLoop = openLoop(0);
        }
        else {
            if (ip != anchorIp) {
                abort("trace does not start at its anchor");
                return;
            }

            // the static types of the values of the exit a side trace starts at
            Map<Integer, IRType> knownLocals = new HashMap<>();
            Map<Integer, IRType> knownStack = new HashMap<>();
            if (sideExit != null) {
                FrameState exitState = sideExit.state();
                int[] indices = exitState.localIndices();
                for (int i = 0; i < indices.length; i++) {
                    IRType type = sideExit.typeOf(i);
                    if (type != null) knownLocals.put(indices[i], type);
                }
                for (int i = 0; i < exitState.stackSize(); i++) {
                    IRType type = sideExit.typeOf(indices.length + i);
                    if (type != null) knownStack.put(i, type);
                }
            }

            for (int i = 0; i < top.sp; i++) {
                IRType known = knownStack.get(i);
                stack.add(known != null && IRType.isExact(known) ? builder.stackValue(i, known) : builder.stackValue(i));
            }

            for (int i = 0; i < metadata.locals(); i++) {
                TObject value = top.locals[i];
                if (value == null) continue;
                IRType known = knownLocals.get(i);
                locals.put(i, known != null && IRType.isExact(known) ? builder.local(i, known) : builder.local(i));
            }

            // speculate on the types of the entry values, so that they can be kept unboxed in the trace;
            // a failing speculation restores the entry state, which has to include the locals
            State entryState = state();
            for (int i = 0; i < top.sp; i++) {
                stack.set(i, speculateEntry(stack.get(i), top.stack[i], entryState));
            }
            for (int i = 0; i < metadata.locals(); i++) {
                TObject value = top.locals[i];
                if (value == null) continue;
                locals.put(i, speculateEntry(locals.get(i), value, entryState));
            }
            // the header itself is opened by record()
        }
    }

    private IRValue speculateEntry(IRValue value, TObject runtime, State entryState) {
        IRType type = IRType.from(runtime, false);
        if (!IRType.isExact(type) || typeOf(value).equals(type)) return value;
        GuardBool guard = builder.guard(builder.isType(value, type), entryState.frameState, entryState.values);
        Pi pi = (Pi) builder.pi(value, type);
        guard.setNarrowed(pi);
        guard.setSideTraceable(false);
        return pi;
    }

    private void complete() {
        finished = true;
        getCurrentThread().setInterpreter(restore);
        try {
            graph.finish();
            process.getCompiler().debug(() -> "recorded trace of " + process.getEntry() + "\n" + graph);
        }
        catch (RuntimeException e) {
            process.abort("invalid trace: " + e);
            return;
        }
        process.compile();
    }

    private void abort(String reason) {
        if (finished) return;
        finished = true;
        getCurrentThread().setInterpreter(restore);
        process.abort(reason + " (at ip " + ip + ")");
    }

    /**
     * @return the interpreter state before the current instruction (including the states of the
     * callers of inlined functions)
     */
    private State state() {
        List<IRValue> values = new ArrayList<>();
        FrameState frameState = null;
        for (Iterator<CallerFrame> it = callers.descendingIterator(); it.hasNext(); ) {
            CallerFrame caller = it.next();
            frameState = frameState(frameState, caller.metadata, caller.owner, caller.resumeIp,
                    caller.line, caller.locals, caller.stack, values);
        }
        frameState = frameState(frameState, metadata, owner, ip, line, locals, stack, values);
        return new State(frameState, values);
    }

    private FrameState frameState(FrameState caller, VirtualFunction.VirtualMetadata metadata, IRValue owner,
                                         int ip, int line, Map<Integer, IRValue> locals, List<IRValue> stack,
                                         List<IRValue> values) {
        if (caller != null) values.add(owner);
        List<Integer> indices = new ArrayList<>(locals.keySet());
        Collections.sort(indices);
        int[] localIndices = new int[indices.size()];
        // dead locals are not needed by the interpreter, keeping them out of the state allows
        // removing the computations of their values (e.g. allocations)
        BitSet live = LoopAnalysis.liveLocals(metadata, ip);
        for (int i = 0; i < indices.size(); i++) {
            int index = indices.get(i);
            localIndices[i] = index;
            values.add(live == null || live.get(index) ? locals.get(index) : builder.nullValue());
        }
        values.addAll(stack);
        if (caller == null) return new FrameState(ip, line, localIndices, stack.size());
        return new FrameState(caller, ObjectCache.putId(metadata), ip, line, localIndices, stack.size());
    }

    private GuardBool guard(IRValue condition, State state) {
        return builder.guard(condition, state.frameState, state.values);
    }

    private final Map<List<Object>, Integer> sites = new HashMap<>();

    /**
     * Sets the current line and the source site attached to subsequently recorded effects.
     */
    private void setLine(int line) {
        this.line = line;
        List<Object> key = new ArrayList<>();
        for (Iterator<CallerFrame> it = callers.descendingIterator(); it.hasNext(); ) {
            CallerFrame caller = it.next();
            key.add(caller.metadata);
            key.add(caller.line);
        }
        key.add(metadata);
        key.add(line);
        builder.setSite(sites.computeIfAbsent(key, k -> {
            int frames = k.size() / 2;
            VirtualFunction.VirtualMetadata[] inlined = new VirtualFunction.VirtualMetadata[frames - 1];
            int[] lines = new int[frames - 1];
            for (int i = 1; i < frames; i++) {
                inlined[i - 1] = (VirtualFunction.VirtualMetadata) k.get(2 * i);
                lines[i - 1] = (int) k.get(2 * i + 1);
            }
            return ObjectCache.putId(new SourceSite((int) k.get(1), inlined, lines));
        }));
    }

    private GlobalRef global(int index) {
        return new GlobalRef(ObjectCache.putId(frame.getModule()), index);
    }

    private void push(IRValue value) {
        stack.add(value);
    }

    private IRValue popValue() {
        return stack.remove(stack.size() - 1);
    }

    private IRValue peek() {
        return stack.get(stack.size() - 1);
    }

    private TObject runtimeTop(int offset) {
        return frame.stack[frame.sp - 1 - offset];
    }

    private IRType typeOf(IRValue value) {
        return graph.typeMap().getType(value);
    }

    /**
     * Speculates that the given value has the (primitive) type of the given runtime object.
     * @return the narrowed value
     */
    private IRValue narrow(IRValue value, TObject runtime, State state) {
        IRType type = IRType.from(runtime, false);
        if (!IRType.isExact(type)) return value;
        return narrowTo(value, type, state);
    }

    /**
     * Guards that the value has the given type and returns the narrowed value.
     */
    private IRValue narrowTo(IRValue value, IRType type, State state) {
        IRType known = typeOf(value);
        if (known.equals(type)) return value;

        Pi existing = narrowed.get(value);
        if (existing != null && existing.type.equals(type)) return existing;

        guard(builder.isType(value, type), state);
        IRValue pi = builder.pi(value, type);
        if (pi instanceof Pi p) {
            narrowed.put(value, p);
        }

        // later uses of the value can use the narrowed version as well
        locals.replaceAll((k, v) -> v == value ? pi : v);
        stack.replaceAll(v -> v == value ? pi : v);
        return pi;
    }

    private static boolean isNumeric(IRType type) {
        return type == IntType.INSTANCE || type == RealType.INSTANCE;
    }

    private OpenLoop openLoop(int headerIp) {
        State entryState = state();
        LoopHeadNode loop = builder.beginLoop(headerIp);
        loop.setEntryState(entryState.frameState, entryState.values);
        int firstGuard = peeledHeaders.getOrDefault(headerIp, branchGuards.size());
        OpenLoop open = new OpenLoop(loop, headerIp, stack.size(), firstGuard);

        for (Map.Entry<Integer, IRValue> local : locals.entrySet()) {
            Phi phi = builder.phi(loop, local.getValue());
            phi.setLocal(local.getKey());
            open.localPhis.put(local.getKey(), phi);
            local.setValue(phi);
        }
        for (int i = 0; i < stack.size(); i++) {
            Phi phi = builder.phi(loop, stack.get(i));
            phi.setStackSlot(i);
            open.stackPhis.add(phi);
            stack.set(i, phi);
        }

        openLoops.put(headerIp, open);
        return open;
    }

    /**
     * Closes the loop of the given header (execution jumps back to it from the current instruction)
     * and completes the trace.
     */
    private void closeLoop(OpenLoop open, int backEdgeIp) {
        if (stack.size() != open.stackSize) {
            abort("inconsistent stack at loop back edge");
            return;
        }

        for (Map.Entry<Integer, Phi> entry : open.localPhis.entrySet()) {
            IRValue current = locals.get(entry.getKey());
            entry.getValue().setBackedge(current != null ? current : entry.getValue());
        }
        for (int i = 0; i < open.stackPhis.size(); i++) {
            open.stackPhis.get(i).setBackedge(stack.get(i));
        }

        // guards of branches leaving the loop are the regular loop exits
        for (int i = open.firstGuard; i < branchGuards.size(); i++) {
            int alternative = branchAlternatives.get(i);
            if (alternative < open.ip || alternative > backEdgeIp) {
                branchGuards.get(i).setLoopExit(true);
            }
        }

        builder.closeLoop(open.loop);
        complete();
    }

    /**
     * Handles a jump of the traced frame from the current instruction to the given target.
     */
    private void onJump(int target) {
        if (target > ip) return;
        OpenLoop open = openLoops.get(target);
        if (open != null) {
            closeLoop(open, ip);
        }
        else if (peeledHeaders.containsKey(target) && callers.isEmpty()) {
            // end of the peeled iteration: the loop is opened when the header is executed again
        }
        else if (kind == Kind.SIDE) {
            // continue in the interpreter at the loop header (where e.g. the image of the loop can take over)
            State state = state();
            FrameState atTarget = new FrameState(target, line, state.frameState.localIndices(), state.frameState.stackSize());
            builder.exit(atTarget, state.values);
            complete();
        }
        else {
            abort("back edge to a loop header outside of the trace");
        }
    }

    /**
     * Records the current instruction (if it belongs to the traced frame). Internal errors
     * during recording abort the trace instead of affecting the executed program.
     */
    private void rec(Runnable recording) {
        if (record()) {
            try {
                recording.run();
            }
            catch (RuntimeException e) {
                if (process.getCompiler().getConfiguration().debug()) e.printStackTrace(System.err);
                abort("internal error while recording: " + e);
            }
        }
    }

    private void unsupported(String what) {
        rec(() -> {
            abort("unsupported instruction " + what);
        });
    }


    /* ------------------------------------------------------------------ */
    /*  recorded instructions                                             */
    /* ------------------------------------------------------------------ */

    @Override
    public void pushNull() {
        rec(() -> push(builder.nullValue()));
        super.pushNull();
    }

    @Override
    public void pushInt(byte value) {
        rec(() -> push(builder.integer(value)));
        super.pushInt(value);
    }

    @Override
    public void pushBool(byte value) {
        rec(() -> push(builder.bool(value == 1)));
        super.pushBool(value);
    }

    @Override
    public void loadConst(byte b1, byte b2) {
        rec(() -> {
            Pool pool = frame.getModule().getPool();
            push(constant(pool.loadConstant(b1, b2)));
        });
        super.loadConst(b1, b2);
    }

    private IRValue constant(TObject obj) {
        if (obj instanceof TString s) return builder.string(s.getValue());
        if (obj instanceof TReal r) return builder.real(r.getValue());
        if (obj instanceof TBoolean b) return builder.bool(b.getValue());
        if (obj instanceof TInteger i) return builder.integer(i.getValue());
        if (obj == com.tscript.runtime.typing.Null.INSTANCE) return builder.nullValue();
        return builder.constant(obj);
    }

    @Override
    public void pushThis() {
        rec(() -> push(ownerValue()));
        super.pushThis();
    }

    @Override
    public void loadBuiltin(byte b1, byte b2) {
        rec(() -> push(builder.builtin(Conversion.from2Bytes(b1, b2))));
        super.loadBuiltin(b1, b2);
    }

    @Override
    public void pop() {
        rec(() -> pop0());
        super.pop();
    }

    private void pop0() {
        popValue();
    }

    @Override
    public void dup() {
        rec(() -> push(peek()));
        super.dup();
    }

    @Override
    public void dup2() {
        rec(() -> {
            IRValue top = popValue();
            IRValue below = peek();
            push(top);
            push(below);
            push(top);
        });
        super.dup2();
    }

    @Override
    public void rot(byte depth) {
        rec(() -> push(stack.remove(stack.size() - 1 - depth)));
        super.rot(depth);
    }

    @Override
    public void newLine(int line) {
        rec(() -> setLine(line));
        super.newLine(line);
    }

    @Override
    public void loadGlobal(byte address) {
        rec(() -> push(builder.loadGlobal(global(address))));
        super.loadGlobal(address);
    }

    @Override
    public void storeGlobal(byte address) {
        rec(() -> builder.storeGlobal(global(address), popValue()));
        super.storeGlobal(address);
    }

    @Override
    public void loadLocal(byte address) {
        rec(() -> {
            IRValue value = locals.get((int) address);
            if (value == null) {
                abort("load of undefined local");
            }
            else {
                push(value);
            }
        });
        super.loadLocal(address);
    }

    @Override
    public void storeLocal(byte address) {
        rec(() -> locals.put((int) address, popValue()));
        super.storeLocal(address);
    }

    @Override
    public void binaryOperation(Opcode opcode) {
        rec(() -> recordBinaryOperation(opcode));
        super.binaryOperation(opcode);
    }

    private void recordBinaryOperation(Opcode opcode) {
        State state = state();
        TObject rightObj = runtimeTop(0);
        TObject leftObj = runtimeTop(1);

        IRType lt = IRType.from(leftObj, false);
        IRType rt = IRType.from(rightObj, false);

        boolean valid = switch (opcode) {
            case ADD -> (isNumeric(lt) && isNumeric(rt))
                    || (lt == StrType.INSTANCE && IRType.isPrimitive(rt))
                    || (rt == StrType.INSTANCE && IRType.isPrimitive(lt));
            case SUB, MUL, DIV, POW, LT, GT, LEQ, GEQ -> isNumeric(lt) && isNumeric(rt);
            case IDIV, MOD, SHL, SHR, USHR -> lt == IntType.INSTANCE && rt == IntType.INSTANCE;
            case AND, OR, XOR -> (lt == IntType.INSTANCE && rt == IntType.INSTANCE)
                    || (lt == BoolType.INSTANCE && rt == BoolType.INSTANCE);
            default -> false;
        };

        if (!valid) {
            abort("unsupported operand types " + lt + " " + opcode + " " + rt);
            return;
        }

        IRValue rhs = narrow(popValue(), rightObj, state);
        IRValue lhs = narrow(popValue(), leftObj, state);

        IRValue result = switch (opcode) {
            case ADD -> builder.add(lhs, rhs);
            case SUB -> builder.sub(lhs, rhs);
            case MUL -> builder.mul(lhs, rhs);
            case DIV -> builder.div(lhs, rhs);
            case IDIV -> builder.idiv(lhs, rhs);
            case MOD -> builder.mod(lhs, rhs);
            case POW -> builder.pow(lhs, rhs);
            case AND -> builder.and(lhs, rhs);
            case OR -> builder.or(lhs, rhs);
            case XOR -> builder.xor(lhs, rhs);
            case SHL -> builder.shl(lhs, rhs);
            case SHR -> builder.shr(lhs, rhs);
            case USHR -> builder.ushr(lhs, rhs);
            case LT -> builder.lt(lhs, rhs);
            case GT -> builder.gt(lhs, rhs);
            case LEQ -> builder.leq(lhs, rhs);
            case GEQ -> builder.geq(lhs, rhs);
            default -> throw new AssertionError("Unknown opcode: " + opcode);
        };

        push(result);
    }

    @Override
    public void equals(boolean shouldBeEqual) {
        rec(() -> {
            State state = state();
            IRValue rhs = narrow(popValue(), runtimeTop(0), state);
            IRValue lhs = narrow(popValue(), runtimeTop(1), state);
            IRValue equals = builder.equals(lhs, rhs);
            push(shouldBeEqual ? equals : builder.not(equals));
        });
        super.equals(shouldBeEqual);
    }

    @Override
    public void not() {
        rec(() -> {
            TObject obj = runtimeTop(0);
            IRType type = IRType.from(obj, false);
            if (type != IntType.INSTANCE && type != BoolType.INSTANCE) {
                abort("unsupported operand type for not: " + type);
            }
            else {
                push(builder.not(narrow(popValue(), obj, state())));
            }
        });
        super.not();
    }

    @Override
    public void negate() {
        rec(() -> {
            TObject obj = runtimeTop(0);
            IRType type = IRType.from(obj, false);
            if (!isNumeric(type)) {
                abort("unsupported operand type for negation: " + type);
            }
            else {
                push(builder.neg(narrow(popValue(), obj, state())));
            }
        });
        super.negate();
    }

    @Override
    public void posivate() {
        rec(() -> {
            TObject obj = runtimeTop(0);
            IRType type = IRType.from(obj, false);
            if (!isNumeric(type)) {
                abort("unsupported operand type for unary plus: " + type);
            }
            else {
                push(builder.pos(narrow(popValue(), obj, state())));
            }
        });
        super.posivate();
    }

    @Override
    public void getType() {
        rec(() -> push(builder.typeof(popValue())));
        super.getType();
    }

    /**
     * Pops the given number of values; operands like arguments and literal items are pushed
     * from left to right (see {@code BaseInterpreter.popInOrder}).
     *
     * @return the values in the order they were pushed
     */
    private List<IRValue> popValuesInOrder(int count) {
        IRValue[] values = new IRValue[count];
        for (int i = count - 1; i >= 0; i--) values[i] = popValue();
        return new ArrayList<>(Arrays.asList(values));
    }

    @Override
    public void makeArray(int size) {
        rec(() -> {
            push(builder.array(popValuesInOrder(size)));
        });
        super.makeArray(size);
    }

    @Override
    public void makeDict(int size) {
        rec(() -> {
            List<IRValue> keysAndValues = popValuesInOrder(2 * size);
            List<IRValue> keys = new ArrayList<>();
            List<IRValue> values = new ArrayList<>();
            for (int i = 0; i < keysAndValues.size(); i += 2) {
                keys.add(keysAndValues.get(i));
                values.add(keysAndValues.get(i + 1));
            }
            push(builder.dict(keys, values));
        });
        super.makeDict(size);
    }

    @Override
    public void makeRange() {
        rec(() -> {
            TObject to = runtimeTop(0);
            TObject from = runtimeTop(1);
            if (!(to instanceof TInteger) || !(from instanceof TInteger)) {
                abort("invalid range bounds");
            }
            else {
                State state = state();
                IRValue toValue = narrow(popValue(), to, state);
                IRValue fromValue = narrow(popValue(), from, state);
                push(builder.range(fromValue, toValue));
            }
        });
        super.makeRange();
    }

    @Override
    public void containerRead() {
        rec(() -> {
            IRValue key = popValue();
            IRValue container = popValue();
            push(builder.containerRead(container, key));
        });
        super.containerRead();
    }

    @Override
    public void containerWrite() {
        rec(() -> {
            IRValue value = popValue();
            IRValue key = popValue();
            IRValue container = popValue();
            builder.containerWrite(container, key, value);
        });
        super.containerWrite();
    }

    @Override
    public void jumpTo(byte b1, byte b2) {
        rec(() -> onJump(Conversion.from2Bytes(b1, b2)));
        super.jumpTo(b1, b2);
    }

    @Override
    public void branch(byte b1, byte b2, boolean ifTrue) {
        rec(() -> {
            int target = Conversion.from2Bytes(b1, b2);
            State state = state();
            boolean truthy = TNIUtils.isTrue(runtimeTop(0));
            boolean jumps = truthy == ifTrue;

            IRValue condition = builder.truthy(popValue());
            if (!truthy) condition = builder.not(condition);

            recordBranchGuard(guard(condition, state), jumps ? ip + 1 : target);
            if (jumps) onJump(target);
        });
        super.branch(b1, b2, ifTrue);
    }

    private void recordBranchGuard(GuardBool guard, int alternative) {
        if (!callers.isEmpty()) return; // branches of inlined functions never leave a loop of the trace
        branchGuards.add(guard);
        branchAlternatives.add(alternative);
    }

    @Override
    public void getIterator() {
        rec(() -> {
            IRValue iterable = popValue();
            if (iterable instanceof com.tscript.runtime.jit.comp.ir.nodes.Range range) {
                // iterate the range without allocating it
                push(builder.newRangeIterator(range.getFrom(), range.getTo()));
            }
            else {
                push(builder.getIterator(iterable));
            }
        });
        super.getIterator();
    }

    @Override
    public void branchIterator(byte b1, byte b2) {
        rec(() -> {
            int target = Conversion.from2Bytes(b1, b2);
            TObject itrObj = runtimeTop(0);
            if (!(itrObj instanceof IteratorObject itr)) {
                abort("not an iterator");
            }
            else {
                State state = state();
                boolean hasNext = itr.hasNext();
                IRValue iterator = narrow(popValue(), itr, state);
                IRValue condition = builder.iterHasNext(iterator);
                if (!hasNext) condition = builder.not(condition);
                recordBranchGuard(guard(condition, state), hasNext ? target : ip + 1);
                if (hasNext) push(iterator);
                else onJump(target);
            }
        });
        super.branchIterator(b1, b2);
    }

    @Override
    public void iteratorNext() {
        rec(() -> {
            State state = state();
            IRValue iterator = narrow(popValue(), runtimeTop(0), state);
            IRValue next = builder.iterNext(iterator);
            push(iterator);
            push(next);
        });
        super.iteratorNext();
    }

    @Override
    public void callInplace(byte argCount) {
        rec(() -> recordCall(argCount));
        super.callInplace(argCount);
    }

    private void recordCall(int argCount) {
        TObject callee = runtimeTop(0);
        State state = state();

        IRValue called = popValue();
        List<IRValue> args = popValuesInOrder(argCount);

        if (isSelfTailCall(callee, argCount)) {
            // return f(...) inside of f: continue at the function entry with the new arguments
            guard(builder.isSelf(called), state);
            locals.clear();
            for (int i = argCount - 1; i >= 0; i--) push(args.get(i));
            closeLoop(entryLoop, ip);
            return;
        }

        if (!(callee instanceof Callable)) {
            abort("call of a non callable object");
            return;
        }

        if (shouldInline(callee, argCount)) {
            enterInlined((VirtualFunction) callee, called, args, state);
            return;
        }

        if (callee instanceof VirtualType type && shouldInlineConstructor(type, argCount)) {
            // object creation: allocate the object and continue in its constructor
            guard(builder.isIdentical(called, type), state);
            IRValue object = builder.newObject(type);
            Function constructor = type.getDeclaredConstructor();
            if (constructor == null) push(object);
            else enterFrame((VirtualFunction) constructor, object, args);
            return;
        }

        IRValue call = builder.call(called, args);
        pendingCall = new PendingCall(call, ip + 1, frame.sp - argCount);
    }

    /**
     * @return true if the instantiation of the given class should be inlined: all classes of its
     * hierarchy are classes of the program and it has a public constructor that may be inlined
     */
    private boolean shouldInlineConstructor(VirtualType type, int argCount) {
        if (type.isAbstract()) return false;
        // the super objects are created with the object (see VirtualType.newInstance)
        for (com.tscript.runtime.typing.Type t = type.getSuperType(); t != null; t = t.getSuperType()) {
            if (!(t instanceof VirtualType)) return false;
        }
        if (type.getConstructorVisibility() != Visibility.PUBLIC) return false;
        Function constructor = type.getDeclaredConstructor();
        if (constructor == null) return argCount == 0;
        return shouldInline(constructor, argCount);
    }

    private boolean shouldInline(TObject callee, int argCount) {
        if (!(callee instanceof VirtualFunction function)) return false;
        var config = process.getCompiler().getConfiguration();
        if (callers.size() >= config.maxInlineDepth()) return false;
        // missing arguments are filled with the default values of the parameters (see Callable.call)
        Parameters parameters = function.getParameters(getCurrentThread());
        if (argCount > parameters.count() || argCount <= parameters.getLastNonDefinedParameterIndex()) return false;

        VirtualFunction.VirtualMetadata target = function.getMetadata();
        if (target == metadata) return false;
        for (CallerFrame caller : callers) {
            if (caller.metadata == target) return false;
        }

        int size = LoopAnalysis.inlineSize(target);
        return size >= 0 && size <= config.maxInlineSize() && recorded + size < lengthLimit;
    }

    /**
     * Continues recording inside of the called function (inlining).
     */
    private void enterInlined(VirtualFunction function, IRValue called, List<IRValue> args, State state) {
        int metadataId = ObjectCache.putId(function.getMetadata());
        guard(builder.isCallee(called, metadataId), state);
        enterFrame(function, builder.functionOwner(called), args);
    }

    /**
     * Continues recording in a new (inlined) frame of the given function.
     */
    private void enterFrame(VirtualFunction function, IRValue calleeOwner, List<IRValue> args) {
        enterFrame(function, calleeOwner, args, false);
    }

    /**
     * @param discardResult true if the return value is not pushed onto the stack of the caller (super constructors)
     */
    private void enterFrame(VirtualFunction function, IRValue calleeOwner, List<IRValue> args, boolean discardResult) {
        List<TObject> defaults = function.getParameters(getCurrentThread()).getTail(args.size());
        if (!defaults.isEmpty()) {
            args = new ArrayList<>(args);
            for (TObject value : defaults) args.add(defaultValue(value));
        }

        callers.push(new CallerFrame(frame, metadata, loopHeaders, locals, stack, line, ip + 1, owner, discardResult));

        frame = null; // adopted when the interpreter executes the first instruction of the function
        metadata = function.getMetadata();
        loopHeaders = LoopAnalysis.loopHeaders(metadata);
        locals = new HashMap<>();
        stack = new ArrayList<>();
        // the arguments are passed on the stack, the first argument on top
        for (int i = args.size() - 1; i >= 0; i--) stack.add(args.get(i));
        owner = calleeOwner;
        setLine(-1);
    }

    /**
     * The value of a missing argument. Each call gets its own copy of an Array or
     * Dictionary default (see Parameters.getTail), so these are allocated by the trace
     * (as an Array or Dictionary literal would be) instead of being a constant, which
     * would be shared by all executions of the trace.
     */
    private IRValue defaultValue(TObject value) {
        if (value instanceof TArray array) {
            List<IRValue> items = new ArrayList<>();
            for (TObject item : array.getValue()) items.add(defaultValue(item));
            return builder.array(items);
        }
        if (value instanceof TDictionary dictionary) {
            List<IRValue> keys = new ArrayList<>();
            List<IRValue> values = new ArrayList<>();
            for (Map.Entry<TObject, TObject> entry : dictionary.getValue().entrySet()) {
                keys.add(defaultValue(entry.getKey()));
                values.add(defaultValue(entry.getValue()));
            }
            return builder.dict(keys, values);
        }
        return constant(value);
    }

        private void leaveInlined() {
        CallerFrame caller = callers.pop();
        frame = caller.frame;
        metadata = caller.metadata;
        loopHeaders = caller.loopHeaders;
        locals = caller.locals;
        stack = caller.stack;
        owner = caller.owner;
        setLine(caller.line);
    }

    private boolean isSelfTailCall(TObject callee, int argCount) {
        return kind == Kind.FUNCTION
                && callers.isEmpty()
                && entryLoop != null
                && stack.isEmpty()
                && callee instanceof VirtualFunction function
                && function.getMetadata() == metadata
                && function.getOwner() == frame.getOwner()
                && function.getParameters(getCurrentThread()).count() == argCount
                && entryLoop.stackSize == argCount
                && LoopAnalysis.isReturnAt(metadata, ip + 1);
    }

    @Override
    public void returnFunction() {
        rec(() -> {
            if (!callers.isEmpty()) {
                // return from an inlined function
                IRValue result = popValue();
                boolean discard = callers.peek().discardResult();
                leaveInlined();
                if (!discard) push(result);
            }
            else if (allowReturn) {
                builder.returnValue(popValue());
                complete();
            }
            else {
                abort("return inside of a trace running on an interpreter frame");
            }
        });
        super.returnFunction();
    }


    /* ------------------------------------------------------------------ */
    /*  members                                                           */
    /* ------------------------------------------------------------------ */

    @Override
    public void loadInternal(byte b1, byte b2) {
        rec(() -> push(builder.loadMember(ownerValue(), MemberAccess.INTERNAL, Conversion.from2Bytes(b1, b2), null)));
        super.loadInternal(b1, b2);
    }

    @Override
    public void storeInternal(byte b1, byte b2) {
        rec(() -> builder.storeMember(ownerValue(), popValue(), MemberAccess.INTERNAL, Conversion.from2Bytes(b1, b2), null));
        super.storeInternal(b1, b2);
    }

    @Override
    public void loadExternal(byte b1, byte b2) {
        rec(() -> {
            String name = frame.getModule().getPool().loadName(b1, b2);
            TObject runtime = runtimeTop(0);
            State state = state();
            push(loadMember(popValue(), runtime, name, MemberAccess.EXTERNAL, state));
        });
        super.loadExternal(b1, b2);
    }

    @Override
    public void storeExternal(byte b1, byte b2) {
        rec(() -> {
            String name = frame.getModule().getPool().loadName(b1, b2);
            TObject runtime = runtimeTop(0);
            State state = state();
            IRValue object = popValue();
            storeMember(object, runtime, popValue(), name, MemberAccess.EXTERNAL, state);
        });
        super.storeExternal(b1, b2);
    }

    @Override
    public void loadSuper(byte b1, byte b2) {
        rec(() -> {
            String name = frame.getModule().getPool().loadName(b1, b2);
            TObject superObject = getCurrentThread().getFrame().getOwner().getSuper();
            IRValue object = builder.getSuper(ownerValue());
            push(loadMember(object, superObject, name, MemberAccess.SUPER, state()));
        });
        super.loadSuper(b1, b2);
    }

    @Override
    public void storeSuper(byte b1, byte b2) {
        rec(() -> {
            String name = frame.getModule().getPool().loadName(b1, b2);
            TObject superObject = getCurrentThread().getFrame().getOwner().getSuper();
            State state = state();
            IRValue object = builder.getSuper(ownerValue());
            storeMember(object, superObject, popValue(), name, MemberAccess.SUPER, state);
        });
        super.storeSuper(b1, b2);
    }

    @Override
    public void dispatchInternal(byte b1, byte b2) {
        rec(() -> {
            String name = frame.getModule().getPool().loadName(b1, b2);
            TObject owner = getCurrentThread().getFrame().getOwner();
            State state = state();
            int[] path = dispatchPath(owner, name);
            if (path == null) {
                push(builder.loadMember(ownerValue(), MemberAccess.DISPATCH, -1, name));
                return;
            }
            // like a virtual call with an inline cache: the method is resolved while tracing and
            // read at a fixed index, guarded by the exact types of the complete object and the
            // super objects walked
            IRValue complete = builder.completeObject(ownerValue());
            IRValue holder = holderOf(complete, BaseInterpreter.completeObject(owner), path.length - 1, state);
            push(builder.loadMember(holder, MemberAccess.FIELD, path[path.length - 1], name));
        });
        super.dispatchInternal(b1, b2);
    }

    /**
     * Resolves DISPATCH_INTERNAL the way the interpreter does (see
     * {@link BaseInterpreter#dispatchedMember}).
     * @return null if the call cannot be specialized, otherwise the path as of {@link #memberPath}
     * from the complete object
     */
    private static int[] dispatchPath(TObject owner, String name) {
        com.tscript.runtime.typing.Type caller = owner.getType();
        TObject part = BaseInterpreter.completeObject(owner);
        int depth = 0;
        while (part instanceof VirtualObject instance) {
            Integer index = instance.getType().getInstanceFields().get(name);
            if (index != null) {
                Member member = instance.member(index);
                if (member.getVisibility() != Visibility.PRIVATE || instance.getType() == caller) {
                    TObject method = member.get();
                    if (method == com.tscript.runtime.typing.Null.INSTANCE || !(method instanceof Callable)) return null;
                    int[] path = new int[depth + 1];
                    path[depth] = index;
                    return path;
                }
            }
            part = part.getSuper();
            depth++;
        }
        return null;
    }

    /**
     * Records a read of a member by name (with the given access, {@link MemberAccess#EXTERNAL} or
     * {@link MemberAccess#SUPER}). If the object is a class instance, the lookup is done while
     * tracing and guarded by the exact types of the objects of the class hierarchy that were
     * walked, so that the member is read at a fixed index.
     */
    private IRValue loadMember(IRValue object, TObject runtime, String name, MemberAccess access, State state) {
        int[] path = memberPath(runtime, name, access, false);
        if (path == null) return builder.loadMember(object, access, -1, name);
        IRValue holder = holderOf(object, runtime, path.length - 1, state);
        return builder.loadMember(holder, MemberAccess.FIELD, path[path.length - 1], name);
    }

    private void storeMember(IRValue object, TObject runtime, IRValue value, String name, MemberAccess access, State state) {
        int[] path = memberPath(runtime, name, access, true);
        if (path == null) {
            builder.storeMember(object, value, access, -1, name);
            return;
        }
        IRValue holder = holderOf(object, runtime, path.length - 1, state);
        builder.storeMember(holder, value, MemberAccess.FIELD, path[path.length - 1], name);
    }

    /**
     * Guards the types of the object and its first super objects and returns the super object
     * at the given depth.
     */
    private IRValue holderOf(IRValue object, TObject runtime, int depth, State state) {
        IRValue current = narrowTo(object, IRType.from(runtime, false), state);
        for (int i = 0; i < depth; i++) {
            runtime = runtime.getSuper();
            current = narrowTo(builder.getSuper(current), IRType.from(runtime, false), state);
        }
        return current;
    }

    /**
     * Resolves an access by name the way the interpreter does (searching the object and then its
     * super objects).
     * @return null if the access cannot be specialized, otherwise an array whose length - 1 is
     * the number of super objects walked and whose last element is the index of the member
     */
    private static int[] memberPath(TObject object, String name, MemberAccess access, boolean write) {
        int depth = 0;
        while (object instanceof VirtualObject instance) {
            Integer index = instance.getType().getInstanceFields().get(name);
            if (index != null) {
                Member member = instance.member(index);
                Visibility minimum = access == MemberAccess.SUPER ? Visibility.PROTECTED : Visibility.PUBLIC;
                // an inaccessible member is skipped, the search continues with the super object
                // (as TNIUtils.searchMember with a visibility)
                if (member.getVisibility().ordinal() <= minimum.ordinal()) {
                    if (write && !member.isMutable()) return null;
                    int[] path = new int[depth + 1];
                    path[depth] = index;
                    return path;
                }
            }
            else if (instance.getType().loadMember(name) != null) {
                // a static member reached through the instance: looked up by the generic path
                return null;
            }
            object = object.getSuper();
            depth++;
        }
        return null;
    }

    /* ------------------------------------------------------------------ */
    /*  function objects                                                  */
    /* ------------------------------------------------------------------ */

    @Override
    public void loadVirtual(byte b1, byte b2) {
        rec(() -> {
            int index = Conversion.from2Bytes(b1, b2);
            var module = frame.getModule();
            VirtualFunction function = module.getFunctionArea().loadFunction(index);
            push(builder.newFunction(ObjectCache.putId(module), index, ObjectCache.putId(function.getMetadata()), null));
        });
        super.loadVirtual(b1, b2);
    }

    @Override
    public void setOwner() {
        rec(() -> {
            IRValue function = popValue();
            IRValue owner = popValue();
            if (function instanceof NewFunction created && created.getOwner() == null) {
                // the function was just created (methods are bound to their instance by the constructor)
                push(builder.newFunction(created.moduleId, created.index, created.metadataId, owner));
            }
            else {
                abort("SET_OWNER of a function that was not created in the trace");
            }
        });
        super.setOwner();
    }

    private IRValue ownerValue() {
        return owner != null ? owner : builder.thisValue();
    }


    /* ------------------------------------------------------------------ */
    /*  names looked up at runtime                                        */
    /* ------------------------------------------------------------------ */

    @Override
    public void loadName(byte b1, byte b2) {
        rec(() -> recordLoadName(frame.getModule().getPool().loadName(b1, b2)));
        super.loadName(b1, b2);
    }

    /**
     * Records LOAD_NAME. The lookup of the interpreter (see {@link BaseInterpreter#lookupName}) is
     * done while tracing; the place the name is found at (its binding) is speculated on, and the
     * compiled code loads the value directly from there:
     * <ul>
     *     <li>a name imported by a use directive on the top level of the module: a constant, such
     *     names can not be rebound</li>
     *     <li>a member of the owner or of one of its super objects: read at a fixed index, guarded
     *     by the exact types of the owner and the super objects walked</li>
     *     <li>a member of the module: a global</li>
     *     <li>a builtin</li>
     * </ul>
     * The binding only changes when names are added by use directives, so a guard checks that the
     * frame has no names (only the frame the compiled code runs on can have names, a traced or
     * inlined function never executes a use directive) and that no names were added to the names
     * of a module since the trace was recorded. If the frame has names while tracing, or the owner
     * is not an instance of a class, the name is looked up at runtime ({@link LoadName}).
     */
    private void recordLoadName(String name) {
        VirtualFrame current = frame;
        boolean rootFrame = callers.isEmpty();
        int moduleId = ObjectCache.putId(current.getModule());
        TObject runtimeOwner = current.getOwner();
        IRValue ownerValue = ownerValue();

        if (!current.names.isEmpty()) {
            // names imported in the function: looked up at runtime
            push(builder.loadName(ownerValue, name, moduleId, rootFrame));
            return;
        }

        State state = state();
        GuardBool bindings = guard(builder.nameBindingsHold(BaseInterpreter.nameBindingsVersion(), rootFrame), state);
        bindings.setSideTraceable(false);

        TObject moduleName = BaseInterpreter.loadModuleName(current.getModule(), name);
        if (moduleName != null) {
            push(constant(moduleName));
            return;
        }

        if (runtimeOwner instanceof VirtualFunction function && function.getMetadata() == current.getMetadata()
                && function.getSuper() == null) {
            // a function that is its own owner (the code of a module, a free function or a
            // lambda): its members are the captured variables of a lambda, the same for every
            // function of this code
            if (function.loadMember(name) != null) {
                push(builder.loadName(ownerValue, name, moduleId, rootFrame));
                return;
            }
            guard(builder.isCallee(ownerValue, ObjectCache.putId(current.getMetadata())), state).setSideTraceable(false);
        }
        else if (runtimeOwner != null) {
            int[] path = ownerPath(runtimeOwner, name);
            if (path == null) {
                // not an instance of a class (e.g. a lambda or a native object)
                push(builder.loadName(ownerValue, name, moduleId, rootFrame));
                return;
            }
            int depth = path.length - 1;
            IRValue holder = holderOf(ownerValue, runtimeOwner, depth, state);
            int index = path[depth];
            if (index >= 0) {
                push(builder.loadMember(holder, MemberAccess.FIELD, index, name));
                return;
            }
            // not a member of the owner: the types guarded by holderOf ensure that it is not
            // found there when the trace runs either
        }

        com.tscript.runtime.stroage.Module module = current.getModule();
        Member member = module.loadMember(name);
        if (member != null) {
            int index = 0;
            for (Member m : module.getMembers()) {
                if (m == member) break;
                index++;
            }
            if (module.loadMember(index) == member) {
                push(builder.loadGlobal(new GlobalRef(moduleId, index)));
            }
            else {
                push(builder.loadName(ownerValue, name, moduleId, rootFrame));
            }
            return;
        }

        int builtin = Builtins.indexOf(name);
        if (builtin != -1) {
            push(builder.builtin(builtin));
            return;
        }

        // the name can not be found: the interpreter reports the error, the generic lookup
        // reports it the same way
        push(builder.loadName(ownerValue, name, moduleId, rootFrame));
    }

    /**
     * Resolves step 3 of the name lookup (the members of the owner and of its super objects, see
     * {@link BaseInterpreter#lookupName}) for an owner that is an instance of a class.
     * @return null if the lookup can not be specialized (an object of the hierarchy is not an
     * instance of a class, or the name is a static member of a super class), otherwise an array
     * whose length - 1 is the number of super objects walked (whose types decide the lookup) and
     * whose last element is the index of the member, or -1 if no object of the hierarchy has it
     */
    private static int[] ownerPath(TObject owner, String name) {
        if (!(owner instanceof VirtualObject instance)) return null;
        // the owner itself: all of its members (the members of its type are not searched)
        Integer own = instance.getType().getInstanceFields().get(name);
        if (own != null) return new int[]{own};

        int depth = 0;
        TObject object = owner.getSuper();
        while (object != null) {
            if (!(object instanceof VirtualObject part)) return null;
            depth++;
            Integer index = part.getType().getInstanceFields().get(name);
            if (index != null) {
                Member member = part.member(index);
                if (member.getVisibility().ordinal() <= Visibility.PROTECTED.ordinal()) {
                    int[] path = new int[depth + 1];
                    path[depth] = index;
                    return path;
                }
            }
            else if (part.getType().loadMember(name) != null) {
                // a static member of a super class
                return null;
            }
            object = object.getSuper();
        }
        int[] path = new int[depth + 1];
        path[depth] = -1;
        return path;
    }

    /* ------------------------------------------------------------------ */
    /*  instructions that are not supported in traces                     */
    /* ------------------------------------------------------------------ */

    @Override
    public void loadNative(byte b1, byte b2) {
        unsupported("LOAD_NATIVE");
        super.loadNative(b1, b2);
    }


    @Override
    public void loadType(byte b1, byte b2) {
        unsupported("LOAD_TYPE");
        super.loadType(b1, b2);
    }

    @Override
    public void buildType(byte b1, byte b2) {
        unsupported("BUILD_TYPE");
        super.buildType(b1, b2);
    }



    @Override
    public void loadStatic(byte b1, byte b2) {
        unsupported("LOAD_STATIC");
        super.loadStatic(b1, b2);
    }

    @Override
    public void storeStatic(byte b1, byte b2) {
        unsupported("STORE_STATIC");
        super.storeStatic(b1, b2);
    }


    @Override
    public void enterTry(byte b1, byte b2) {
        unsupported("ENTER_TRY");
        super.enterTry(b1, b2);
    }

    @Override
    public void leaveTry() {
        unsupported("LEAVE_TRY");
        super.leaveTry();
    }

    @Override
    public void throwError() {
        unsupported("THROW");
        super.throwError();
    }

    @Override
    public void callMapped(byte argCount) {
        unsupported("CALL_MAPPED");
        super.callMapped(argCount);
    }

    @Override
    public void toInplaceArgument() {
        unsupported("TO_INP_ARG");
        super.toInplaceArgument();
    }

    @Override
    public void toMappedArgument(byte b1, byte b2) {
        unsupported("TO_MAP_ARG");
        super.toMappedArgument(b1, b2);
    }

    @Override
    public void callSuper(byte argCount) {
        rec(() -> recordSuperCall(argCount));
        super.callSuper(argCount);
    }

    /**
     * The constructor of the super class runs with the super object as its owner. It is inlined
     * (or does nothing if the super class has the default constructor).
     */
    private void recordSuperCall(int argCount) {
        TObject owner = getCurrentThread().getFrame().getOwner();
        if (!(owner instanceof VirtualObject instance) || !(instance.getType().getSuperType() instanceof VirtualType superType)) {
            abort("super constructor call of an unknown class");
            return;
        }
        State state = state();
        List<IRValue> args = popValuesInOrder(argCount);

        // the super class depends on the class of the owner
        IRValue ownerObject = narrowTo(ownerValue(), IRType.from(owner, false), state);
        Function constructor = superType.getDeclaredConstructor();
        if (constructor == null) {
            if (argCount != 0) abort("arguments for the default constructor");
            return;
        }
        if (!shouldInline(constructor, argCount)) {
            abort("super constructor can not be inlined");
            return;
        }
        enterFrame((VirtualFunction) constructor, builder.getSuper(ownerObject), args, true);
    }

    @Override
    public void importModule(byte b1, byte b2) {
        unsupported("IMPORT");
        super.importModule(b1, b2);
    }

    @Override
    public void useMembers() {
        unsupported("USE_MEMBERS");
        super.useMembers();
    }

    @Override
    public void use(byte b1, byte b2) {
        unsupported("USE");
        super.use(b1, b2);
    }



    @Override
    public void extend(byte b1, byte b2, byte flags) {
        unsupported("EXTEND");
        super.extend(b1, b2, flags);
    }

    @Override
    public void pushObject() {
        // the uses of the complete object guard its type (it may be an instance of a sub class)
        rec(() -> push(builder.completeObject(ownerValue())));
        super.pushObject();
    }

}
