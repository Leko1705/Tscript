package com.tscript.runtime.debugger;

/**
 * Receives the events of a program that runs in debug mode
 * ({@link com.tscript.runtime.core.TscriptVM#setDebugger(Debugger)}). The program is
 * controlled and inspected through the {@link DebugSession} passed to each event.
 */
public interface Debugger {

    /**
     * Called once before the first line of the program runs, on the thread that starts
     * the program: set breakpoints here. The program starts when this method returns.
     */
    default void onStart(DebugSession session) {
    }

    /**
     * The program stopped: all its threads are suspended until the session is resumed
     * ({@link DebugSession#resume()}, a step or {@link DebugSession#terminate()}).
     * While it is stopped, the session can inspect threads, frames and values and
     * evaluate expressions.
     * <p>
     * Called on a thread of its own, so it may block (e.g. to read commands).
     */
    void onStop(StopEvent event, DebugSession session);

    /** The program ended with the given exit code. */
    default void onExit(int exitCode) {
    }

}
