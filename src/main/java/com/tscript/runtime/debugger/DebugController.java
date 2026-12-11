package com.tscript.runtime.debugger;

import com.tscript.runtime.core.Frame;
import com.tscript.runtime.core.TThread;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.core.VirtualFrame;
import com.tscript.runtime.core.VirtualObject;
import com.tscript.runtime.stroage.LocalVariable;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.typing.Function;
import com.tscript.runtime.typing.Member;
import com.tscript.runtime.typing.TArray;
import com.tscript.runtime.typing.TBoolean;
import com.tscript.runtime.typing.TDictionary;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.typing.TString;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The debugger of a {@link TscriptVM}: decides when threads stop, suspends and resumes
 * them, and implements the {@link DebugSession} given to the {@link Debugger}.
 * <p>
 * A thread stops in {@link #onNewLine} (breakpoints, steps, pause) or in
 * {@link #onUncaughtError}. It then suspends all other threads, reports the stop to the
 * debugger on a separate thread and waits in {@link #stop} until the session continues.
 * While waiting it executes the evaluations requested by the debugger, since Tscript
 * code can only run on a Tscript thread.
 */
public final class DebugController implements DebugSession {

    private static final int MAX_DISPLAY_LENGTH = 200;

    private enum StepKind { OVER, INTO, OUT }

    /** a step of a thread, started in a frame stack of the given depth */
    private record Step(StepKind kind, int depth) {

        boolean reached(int depth, int ip) {
            return switch (kind) {
                // the first line of a called function is its declaration (parameters): skip it
                case INTO -> ip > 1 || depth <= this.depth;
                case OVER -> depth <= this.depth;
                case OUT -> depth < this.depth;
            };
        }
    }

    private final TscriptVM vm;
    private final Debugger debugger;
    private final ExpressionEvaluator evaluator = new ExpressionEvaluator();

    /** breakpoints by line */
    private final Map<Integer, Set<BreakPoint>> breakPoints = new ConcurrentHashMap<>();
    private volatile boolean stopOnUncaughtErrors = true;
    private volatile boolean pauseRequested = false;
    private final Map<TThread, Step> steps = new ConcurrentHashMap<>();
    /** threads that currently evaluate an expression: they never stop */
    private final Set<TThread> evaluating = ConcurrentHashMap.newKeySet();

    // state of a stop (guarded by this)
    private boolean stopped = false;
    private boolean terminated = false;
    private TThread stoppedThread;
    private Runnable pendingTask;
    /** values shown to the debugger, by id; valid while stopped */
    private final Map<Integer, TObject> values = new HashMap<>();
    private final Map<TObject, Integer> valueIds = new IdentityHashMap<>();

    public DebugController(TscriptVM vm, Debugger debugger) {
        this.vm = Objects.requireNonNull(vm);
        this.debugger = Objects.requireNonNull(debugger);
    }

    // ------------------------------------------------------------------ events of the VM

    /** Called by the VM before the program starts. */
    public void onStart() {
        debugger.onStart(this);
    }

    /** Called by the VM when the program ended. */
    public void onExit(int exitCode) {
        synchronized (this) {
            terminated = true;
            notifyAll();
        }
        debugger.onExit(exitCode);
    }

    /** Called by a thread after it reached a new line (see {@link DebugInterpreter}). */
    public void onNewLine(TThread thread, int line) {
        if (evaluating.contains(thread) || terminated) return;
        VirtualFrame frame = thread.topVirtualFrame();

        if (hitsBreakPoint(thread, frame, line)) {
            stop(thread, StopEvent.Reason.BREAKPOINT, null);
            return;
        }
        Step step = steps.get(thread);
        if (step != null && step.reached(thread.frameStack.size(), frame.ip)) {
            stop(thread, StopEvent.Reason.STEP, null);
            return;
        }
        if (pauseRequested) {
            stop(thread, StopEvent.Reason.PAUSE, null);
        }
    }

    /** Called by a thread before an error it does not catch unwinds its frames. */
    public void onUncaughtError(TThread thread, TObject error) {
        if (!stopOnUncaughtErrors || evaluating.contains(thread) || terminated) return;
        stop(thread, StopEvent.Reason.ERROR, error.getDisplayName());
    }

    private boolean hitsBreakPoint(TThread thread, VirtualFrame frame, int line) {
        Set<BreakPoint> candidates = breakPoints.get(Module.lineOf(line));
        if (candidates == null || candidates.isEmpty()) return false;
        Module module = frame.getModule();
        String included = module.includedFileOf(line);
        for (BreakPoint breakPoint : candidates) {
            if (included != null ? !isFile(breakPoint.location, included) : !isAt(breakPoint.location, module)) continue;
            if (breakPoint.condition == null) return true;
            try {
                TObject result = evaluateOn(thread, scopeOf(frame), breakPoint.condition);
                if (result == TBoolean.TRUE) return true;
            }
            catch (EvaluationException e) {
                // a condition that can not be evaluated stops, so that it can be fixed
                return true;
            }
        }
        return false;
    }

    /** The source file of a line of the module: an included file or the module's own source. */
    private static String sourceFileOf(Module module, int encodedLine) {
        String included = module.includedFileOf(encodedLine);
        return included != null ? included : module.getSourceFile();
    }

    private static boolean isAt(String location, Module module) {
        if (location.equals(module.getCanonicalPath())) return true;
        return isFile(location, module.getSourceFile());
    }

    private static boolean isFile(String location, String source) {
        if (source == null) return false;
        try {
            return Path.of(location).toAbsolutePath().normalize().equals(Path.of(source).toAbsolutePath().normalize());
        }
        catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Stops the program on the current thread: suspends all other threads, reports the
     * stop and waits until the session continues.
     */
    private synchronized void stop(TThread thread, StopEvent.Reason reason, String error) {
        // another thread stopped at the same time: wait for it, then report this stop
        // only if it is caused by this thread's position (breakpoints and errors)
        if (stopped) {
            while (stopped && !terminated) waitQuietly();
            if (terminated || reason == StopEvent.Reason.PAUSE || reason == StopEvent.Reason.STEP) return;
        }
        if (terminated) return;

        stopped = true;
        stoppedThread = thread;
        pauseRequested = false;
        steps.clear();
        for (TThread other : vm.getThreads()) {
            if (other != thread) other.halt();
        }

        VirtualFrame frame = thread.topVirtualFrameOrNull();
        Module module = frame == null ? null : frame.getModule();
        StopEvent event = new StopEvent(thread.getId(), reason,
                module == null ? null : module.getCanonicalPath(),
                module == null ? null : sourceFileOf(module, frame.line()),
                frame == null ? -1 : Module.lineOf(frame.line()),
                error);
        Thread notifier = new Thread(() -> {
            try {
                debugger.onStop(event, this);
            }
            catch (RuntimeException e) {
                e.printStackTrace(vm.getErr());
                resume();
            }
        }, "tscript-debugger-event");
        notifier.setDaemon(true);
        notifier.start();

        while (stopped && !terminated) {
            if (pendingTask != null) {
                Runnable task = pendingTask;
                pendingTask = null;
                task.run();
                notifyAll();
                continue;
            }
            waitQuietly();
        }
    }

    private void waitQuietly() {
        try {
            wait();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ breakpoints

    @Override
    public void addBreakPoint(BreakPoint breakPoint) {
        Set<BreakPoint> atLine = breakPoints.computeIfAbsent(breakPoint.line, k -> ConcurrentHashMap.newKeySet());
        atLine.remove(breakPoint);
        atLine.add(breakPoint);
    }

    @Override
    public void removeBreakPoint(BreakPoint breakPoint) {
        Set<BreakPoint> atLine = breakPoints.get(breakPoint.line);
        if (atLine != null) atLine.remove(breakPoint);
    }

    @Override
    public void setBreakPoints(String location, Set<BreakPoint> breakPoints) {
        for (Set<BreakPoint> atLine : this.breakPoints.values()) {
            atLine.removeIf(b -> b.location.equals(location));
        }
        for (BreakPoint breakPoint : breakPoints) {
            if (!breakPoint.location.equals(location))
                throw new IllegalArgumentException(breakPoint + " is not at " + location);
            addBreakPoint(breakPoint);
        }
    }

    @Override
    public Set<BreakPoint> getBreakPoints() {
        Set<BreakPoint> all = new HashSet<>();
        for (Set<BreakPoint> atLine : breakPoints.values()) all.addAll(atLine);
        return all;
    }

    @Override
    public void setStopOnUncaughtErrors(boolean stop) {
        this.stopOnUncaughtErrors = stop;
    }

    // ------------------------------------------------------------------ execution

    @Override
    public synchronized boolean isStopped() {
        return stopped;
    }

    @Override
    public synchronized void resume() {
        if (!stopped) return;
        stopped = false;
        stoppedThread = null;
        values.clear();
        valueIds.clear();
        for (TThread thread : vm.getThreads()) {
            thread.release();
        }
        notifyAll();
    }

    @Override
    public void stepOver(long threadId) {
        step(threadId, StepKind.OVER);
    }

    @Override
    public void stepInto(long threadId) {
        step(threadId, StepKind.INTO);
    }

    @Override
    public void stepOut(long threadId) {
        step(threadId, StepKind.OUT);
    }

    private synchronized void step(long threadId, StepKind kind) {
        requireStopped();
        TThread thread = thread(threadId);
        // steps.clear() happens when a thread stops, so set the step afterwards
        steps.put(thread, new Step(kind, thread.frameStack.size()));
        resume();
    }

    @Override
    public void pause() {
        pauseRequested = true;
    }

    @Override
    public synchronized void terminate() {
        if (terminated) return;
        terminated = true;
        vm.exit(1);
        for (TThread thread : vm.getThreads()) {
            thread.release();
        }
        stopped = false;
        notifyAll();
    }

    // ------------------------------------------------------------------ inspection

    @Override
    public synchronized List<ThreadInfo> getThreads() {
        requireStopped();
        List<ThreadInfo> threads = new ArrayList<>();
        threads.add(new ThreadInfo(stoppedThread.getId(), threadName(stoppedThread), true));
        for (TThread thread : vm.getThreads()) {
            if (thread != stoppedThread) threads.add(new ThreadInfo(thread.getId(), threadName(thread), false));
        }
        return threads;
    }

    private String threadName(TThread thread) {
        return thread == vm.getMainThread() ? "main" : "Thread-" + thread.getId();
    }

    @Override
    public synchronized List<FrameInfo> getFrames(long threadId) {
        requireStopped();
        List<Frame> frames = frames(thread(threadId));
        List<FrameInfo> infos = new ArrayList<>(frames.size());
        for (int i = 0; i < frames.size(); i++) {
            Frame frame = frames.get(i);
            if (frame instanceof VirtualFrame vframe) {
                Module module = vframe.getModule();
                infos.add(new FrameInfo(i, vframe.getMetadata().name(), module.getCanonicalPath(),
                        sourceFileOf(module, vframe.line()), Module.lineOf(vframe.line()), false));
            }
            else {
                infos.add(new FrameInfo(i, frame.getMetadata().name(), null, null, -1, true));
            }
        }
        return infos;
    }

    @Override
    public synchronized List<Variable> getVariables(long threadId, int frameIndex) {
        requireStopped();
        Frame frame = frame(threadId, frameIndex);
        if (!(frame instanceof VirtualFrame vframe)) return List.of();

        List<Variable> variables = new ArrayList<>();
        TObject owner = vframe.getOwner();
        if (owner instanceof Function function) {
            // lambdas: their closures are members of the function
            for (Member member : function.getMembers()) {
                if (member.get() != null)
                    variables.add(new Variable(member.getName(), Variable.Kind.CLOSURE, value(member.get())));
            }
        }
        else if (owner != null && !(owner instanceof Module)) {
            variables.add(new Variable("this", Variable.Kind.THIS, value(owner)));
        }
        for (Map.Entry<String, TObject> local : locals(vframe).entrySet()) {
            variables.add(new Variable(local.getKey(), Variable.Kind.LOCAL, value(local.getValue())));
        }
        Module module = vframe.getModule();
        variables.add(new Variable(module.getCanonicalPath(), Variable.Kind.MODULE, value(module)));
        return variables;
    }

    @Override
    public synchronized List<Variable> getChildren(int valueId) {
        requireStopped();
        TObject object = values.get(valueId);
        if (object == null) throw new NoSuchElementException("no value with id " + valueId);

        List<Variable> children = new ArrayList<>();
        if (object instanceof TArray array) {
            List<TObject> elements = array.getValue();
            for (int i = 0; i < elements.size(); i++) {
                children.add(new Variable("[" + i + "]", Variable.Kind.ELEMENT, value(elements.get(i))));
            }
        }
        else if (object instanceof TDictionary dictionary) {
            for (Map.Entry<TObject, TObject> entry : new LinkedHashMap<>(dictionary.getValue()).entrySet()) {
                children.add(new Variable(display(entry.getKey()), Variable.Kind.ENTRY, value(entry.getValue())));
            }
        }
        else if (object instanceof Module module) {
            for (Member member : module.getMembers()) {
                if (member.get() != null)
                    children.add(new Variable(member.getName(), Variable.Kind.GLOBAL, value(member.get())));
            }
            module.getUsedNames().forEach((name, value) ->
                    children.add(new Variable(name, Variable.Kind.GLOBAL, value(value))));
        }
        else {
            for (Member member : object.getMembers()) {
                TObject value = member.get();
                if (value == null || isMethodOf(value, object)) continue;
                children.add(new Variable(member.getName(), Variable.Kind.FIELD, value(value)));
            }
            if (object instanceof VirtualObject && object.getSuper() != null) {
                children.add(new Variable("super", Variable.Kind.FIELD, value(object.getSuper())));
            }
        }
        return children;
    }

    /** methods are members too, but no state worth showing */
    private static boolean isMethodOf(TObject value, TObject object) {
        return value instanceof Function function && function.getOwner() == object;
    }

    @Override
    public Value evaluate(long threadId, int frameIndex, String expression) throws EvaluationException {
        TObject result = evaluateInFrame(threadId, frameIndex, expression);
        synchronized (this) {
            return value(result);
        }
    }

    @Override
    public Value setVariable(long threadId, int frameIndex, String name, String expression) throws EvaluationException {
        TObject result = evaluateInFrame(threadId, frameIndex, expression);
        synchronized (this) {
            requireStopped();
            Frame frame = frame(threadId, frameIndex);
            if (!(frame instanceof VirtualFrame vframe))
                throw new EvaluationException("a native frame has no variables");

            for (LocalVariable local : vframe.getMetadata().localVariablesAt(vframe.ip)) {
                if (local.name().equals(name)) {
                    vframe.store(local.slot(), result);
                    return value(result);
                }
            }
            if (vframe.names.containsKey(name)) {
                vframe.names.put(name, result);
                return value(result);
            }
            if (vframe.getOwner() instanceof Function function && setMember(function, name, result))
                return value(result);
            if (setMember(vframe.getModule(), name, result))
                return value(result);
            throw new EvaluationException("unknown variable '" + name + "'");
        }
    }

    @Override
    public Value setChild(int valueId, String name, String expression) throws EvaluationException {
        TObject parent;
        synchronized (this) {
            requireStopped();
            parent = values.get(valueId);
            if (parent == null) throw new NoSuchElementException("no value with id " + valueId);
        }
        TObject result = evaluateInFrame(stoppedThreadId(), 0, expression);
        synchronized (this) {
            if (parent instanceof TArray array && name.startsWith("[") && name.endsWith("]")) {
                try {
                    array.getValue().set(Integer.parseInt(name.substring(1, name.length() - 1)), result);
                    return value(result);
                }
                catch (RuntimeException e) {
                    throw new EvaluationException("invalid index " + name);
                }
            }
            if (setMember(parent, name, result)) return value(result);
            throw new EvaluationException("can not assign '" + name + "'");
        }
    }

    private boolean setMember(TObject object, String name, TObject value) {
        Member member = object.loadMember(name);
        if (member == null) return false;
        return member.set(value, stoppedThread);
    }

    private synchronized long stoppedThreadId() {
        requireStopped();
        return stoppedThread.getId();
    }

    /** Evaluates on the stopped thread (the only one that can run code), in the scope of any frame. */
    private TObject evaluateInFrame(long threadId, int frameIndex, String expression) throws EvaluationException {
        ExpressionEvaluator.Scope scope;
        TThread runner;
        synchronized (this) {
            requireStopped();
            Frame frame = frame(threadId, frameIndex);
            if (!(frame instanceof VirtualFrame vframe))
                throw new EvaluationException("can not evaluate in a native frame");
            scope = scopeOf(vframe);
            runner = stoppedThread;
        }
        if (Thread.currentThread() == runner || evaluating.contains(runner))
            throw new IllegalStateException("evaluate from the debugger's thread, not from the stopped thread");
        return runOnStoppedThread(() -> evaluateOn(runner, scope, expression));
    }

    private interface Evaluation {
        TObject evaluate() throws EvaluationException;
    }

    private synchronized TObject runOnStoppedThread(Evaluation evaluation) throws EvaluationException {
        Object[] result = new Object[1];
        boolean[] done = new boolean[1];
        while (pendingTask != null) waitQuietly();
        pendingTask = () -> {
            try {
                result[0] = evaluation.evaluate();
            }
            catch (EvaluationException e) {
                result[0] = e;
            }
            catch (RuntimeException e) {
                result[0] = new EvaluationException("internal error: " + e);
            }
            done[0] = true;
        };
        notifyAll();
        while (!done[0]) {
            if (!stopped || terminated) throw new EvaluationException("the program continued");
            waitQuietly();
        }
        if (result[0] instanceof EvaluationException e) throw e;
        return (TObject) result[0];
    }

    /** Evaluates on the current thread, which must be {@code thread}. */
    private TObject evaluateOn(TThread thread, ExpressionEvaluator.Scope scope, String expression) throws EvaluationException {
        evaluating.add(thread);
        try {
            return evaluator.evaluate(thread, scope, expression);
        }
        finally {
            evaluating.remove(thread);
        }
    }

    private ExpressionEvaluator.Scope scopeOf(VirtualFrame frame) {
        Map<String, TObject> names = new LinkedHashMap<>();
        Module module = frame.getModule();
        // globals first: locals and closures shadow them
        for (Member member : module.getMembers()) {
            if (member.get() != null && isIdentifier(member.getName())) names.put(member.getName(), member.get());
        }
        module.getUsedNames().forEach((name, value) -> {
            if (isIdentifier(name)) names.put(name, value);
        });
        TObject owner = frame.getOwner();
        TObject self = null;
        if (owner instanceof Function function) {
            for (Member member : function.getMembers()) {
                if (member.get() != null) names.put(member.getName(), member.get());
            }
        }
        else if (!(owner instanceof Module)) {
            self = owner;
        }
        names.putAll(locals(frame));
        return new ExpressionEvaluator.Scope(self, names);
    }

    private static boolean isIdentifier(String name) {
        if (name.isEmpty() || name.equals(ExpressionEvaluator.THIS)) return false;
        for (char c : name.toCharArray()) {
            if (!Character.isLetter(c) && c != '_') return false;
        }
        return true;
    }

    /** the local variables visible at the frame's current instruction, and its used names */
    private static Map<String, TObject> locals(VirtualFrame frame) {
        Map<String, TObject> locals = new LinkedHashMap<>();
        for (LocalVariable local : frame.getMetadata().localVariablesAt(frame.ip)) {
            TObject value = frame.locals[local.slot()];
            if (value != null) locals.put(local.name(), value);
        }
        locals.putAll(frame.names);
        return locals;
    }

    // ------------------------------------------------------------------ helpers

    private void requireStopped() {
        if (!stopped) throw new IllegalStateException("the program is not stopped");
    }

    private TThread thread(long threadId) {
        for (TThread thread : vm.getThreads()) {
            if (thread.getId() == threadId) return thread;
        }
        if (stoppedThread != null && stoppedThread.getId() == threadId) return stoppedThread;
        throw new NoSuchElementException("no thread with id " + threadId);
    }

    /** a copy of the thread's frame stack, innermost first */
    private static List<Frame> frames(TThread thread) {
        // other threads are suspended at their next instruction, which they may not have reached yet
        for (int attempt = 0; ; attempt++) {
            try {
                return new ArrayList<>(thread.frameStack);
            }
            catch (ConcurrentModificationException | NoSuchElementException e) {
                if (attempt == 100) return List.of();
                Thread.onSpinWait();
            }
        }
    }

    private Frame frame(long threadId, int frameIndex) {
        List<Frame> frames = frames(thread(threadId));
        if (frameIndex < 0 || frameIndex >= frames.size())
            throw new NoSuchElementException("no frame " + frameIndex + " in thread " + threadId);
        return frames.get(frameIndex);
    }

    private Value value(TObject object) {
        String type = object.getType() == null ? "?" : object.getType().getName();
        int id = hasChildren(object) ? idOf(object) : 0;
        return new Value(id, type, display(object));
    }

    private int idOf(TObject object) {
        Integer id = valueIds.get(object);
        if (id == null) {
            id = values.size() + 1;
            values.put(id, object);
            valueIds.put(object, id);
        }
        return id;
    }

    private static boolean hasChildren(TObject object) {
        if (object instanceof TArray array) return !array.getValue().isEmpty();
        if (object instanceof TDictionary dictionary) return !dictionary.getValue().isEmpty();
        if (object instanceof Module || object instanceof VirtualObject) return true;
        for (Member member : object.getMembers()) {
            if (member.get() != null && !isMethodOf(member.get(), object)) return true;
        }
        return false;
    }

    /** The value as text. Never runs Tscript code (no __str__ methods). */
    static String display(TObject object) {
        String text;
        try {
            text = object instanceof TString string ? quote(string.getValue()) : object.getDisplayName();
        }
        catch (RuntimeException e) {
            text = "<" + object.getType().getName() + ">";
        }
        if (text.length() > MAX_DISPLAY_LENGTH) text = text.substring(0, MAX_DISPLAY_LENGTH) + "...";
        return text;
    }

    private static String quote(String s) {
        return '"' + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t") + '"';
    }
}
