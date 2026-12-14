package com.tscript.runtime.core;

import com.tscript.projectfile.ProjectFile;
import com.tscript.runtime.VirtualMachine;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugController;
import com.tscript.runtime.debugger.DebugInterpreter;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.jit.JITCompiler;
import com.tscript.runtime.jit.tracing.Profiler;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.loading.*;
import com.tscript.runtime.typing.Callable;
import com.tscript.runtime.typing.TObject;

import java.io.File;
import java.io.PrintStream;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public class TscriptVM implements VirtualMachine {

    public static TscriptVM runnableInstance(File rootPath, PrintStream out, PrintStream err){
        return new TscriptVM(new File[]{rootPath}, out, err);
    }

    public static TscriptVM runnableInstance(File[] rootPaths, PrintStream out, PrintStream err){
        return new TscriptVM(rootPaths, out, err);
    }

    private volatile boolean started = false;

    private final File[] rootPaths;

    private volatile PrintStream out;
    private volatile PrintStream err;

    private volatile ModuleLoader sharedModuleLoader;
    private final Map<Long, TThread> runningThreads;
    private volatile int exitCode = 0;
    private final Set<TerminationListener> terminationListeners = new HashSet<>();
    public ProjectFile projectFile = null;
    private Function<TThread, Interpreter> interpreterSupplier = t -> new Profiler(new BaseInterpreter(t));
    private DebugController debugController;
    private volatile TThread mainThread;
    private JITCompiler jitCompiler;

    private TscriptVM(File[] rootPath, PrintStream out, PrintStream err){
        this.rootPaths = rootPath;
        this.out = out;
        this.err = err;
        this.sharedModuleLoader = new ModuleLoaderImpl(new BruteForcePathResolver(new DirectoryPathResolver(new FileHierarchyPathResolver())));
        this.runningThreads = new ConcurrentHashMap<>();
        this.jitCompiler = getInitialJIT();
    }

    public int execute(String moduleName){
        checkNotRunning();

        started = true;

        Module module;
        try {
            module = sharedModuleLoader.loadModule(rootPaths, moduleName.split("[.]"));
            if (module == null)
                throw new ModuleLoadingException(new NullPointerException());
        }
        catch (ModuleLoadingException ex){
            err.println(ex.getMessage());
            return -1;
        }

        // run the main thread
        Callable entryPoint = module.getEntryPoint();
        TThread thread = spawnThread(entryPoint, List.of());
        mainThread = thread;

        if (debugController != null) debugController.onStart();
        jitCompiler.boot();
        thread.begin();

        // wait for daemon threads
        while (true){
            // a thread removes itself when it ends, also between a check and next()
            java.util.Iterator<TThread> remaining = runningThreads.values().iterator();
            if (!remaining.hasNext()) break;
            TThread toWaitForThread = remaining.next();

            try {
                toWaitForThread.join();
                runningThreads.remove(toWaitForThread.getId());
            }
            catch (InterruptedException ex){
                throw new RuntimeException(ex);
            }
        }

        for (TerminationListener listener : terminationListeners){
            listener.onTermination(this);
        }

        jitCompiler.shutdown();
        if (debugController != null) debugController.onExit(exitCode);
        return exitCode;
    }

    public ModuleLoader getSharedModuleLoader() {
        return sharedModuleLoader;
    }

    public void setSharedModuleLoader(ModuleLoader sharedModuleLoader) {
        checkNotRunning();
        this.sharedModuleLoader = sharedModuleLoader;
    }

    public void setBuildFile(ProjectFile projectFile) {
        checkNotRunning();
        this.projectFile = projectFile;
    }

    /**
     * Runs the program in debug mode: the debugger is told when it stops, and controls
     * it through the {@link DebugSession} it gets. Compiled code would not stop at
     * breakpoints, so the JIT compiler is disabled.
     */
    public void setDebugger(Debugger debugger) {
        Objects.requireNonNull(debugger);
        checkNotRunning();
        DebugController controller = new DebugController(this, debugger);
        debugController = controller;
        jitCompiler = JITCompiler.disabled();
        interpreterSupplier = t -> new DebugInterpreter(new BaseInterpreter(t), controller);
    }

    /** The debug session if a debugger is set, otherwise {@code null}. */
    public DebugSession getDebugSession() {
        return debugController;
    }

    /** Adds breakpoints to the debug session (see {@link #setDebugger(Debugger)}). */
    public void setBreakPoints(Set<BreakPoint> breakPoints) {
        Objects.requireNonNull(breakPoints);
        if (debugController == null)
            throw new IllegalStateException("set a debugger first");
        breakPoints.forEach(debugController::addBreakPoint);
    }

    /** The thread running the boot module, {@code null} before the program started. */
    public TThread getMainThread() {
        return mainThread;
    }

    public void setJitEnabled(boolean jitEnabled) {
        // in debug mode, the JIT compiler stays disabled
        if (debugController != null) return;
        if (jitEnabled) {
            jitCompiler = getInitialJIT();
            interpreterSupplier = t -> new Profiler(new BaseInterpreter(t));
        }
        else {
            jitCompiler = JITCompiler.disabled();
            interpreterSupplier = BaseInterpreter::new;
        }
    }

    public Set<BreakPoint> getBreakPoints() {
        return debugController == null ? Set.of() : debugController.getBreakPoints();
    }

    public void addTerminationListener(TerminationListener listener){
        terminationListeners.add(listener);
    }

    public void removeTerminationListener(TerminationListener listener){
        terminationListeners.remove(listener);
    }

    /** Called when a thread ends with an uncaught error: the program then exits with status 1. */
    public synchronized void reportUncaughtError() {
        if (exitCode == 0) exitCode = 1;
    }

    public synchronized void exit(int status){
        if (!runningThreads.isEmpty())
            exitCode = status;
        for(TThread thread : runningThreads.values()){
            thread.running = false;
        }
        runningThreads.clear();
    }

    public PrintStream getOut() {
        return out;
    }

    public PrintStream getErr() {
        return err;
    }

    public void setOut(PrintStream out) {
        this.out = out;
    }

    public void setErr(PrintStream err) {
        this.err = err;
    }

    public TThread spawnThread(Callable callable, List<TObject> arguments){
        TThread thread = new TThread(this, callable, arguments, interpreterSupplier);
        runningThreads.put(thread.getId(), thread);
        return thread;
    }

    protected void removeThread(Long id){
        runningThreads.remove(id);
    }

    public File[] getRootPaths() {
        return rootPaths;
    }

    public Collection<TThread> getThreads(){
        return runningThreads.values();
    }


    private void checkNotRunning(){
        if (started)
            throw new IllegalStateException("vm already running");
    }

    public JITCompiler getJitCompiler() {
        return jitCompiler;
    }

    private static JITCompiler getInitialJIT(){
        return new JITCompiler();
    }
}
