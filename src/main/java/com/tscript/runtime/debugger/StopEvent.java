package com.tscript.runtime.debugger;

/**
 * Describes why and where a program stopped.
 * @param threadId the thread that stopped (the others are suspended with it)
 * @param reason why it stopped
 * @param module the module the thread stopped in
 * @param sourceFile the source file of that module, {@code null} if unknown
 * @param line the line the thread stopped at
 * @param error for {@link Reason#ERROR}: the uncaught error, otherwise {@code null}
 */
public record StopEvent(long threadId, Reason reason, String module, String sourceFile, int line, String error) {

    public enum Reason {
        /** a breakpoint was hit (its condition, if any, was true) */
        BREAKPOINT,
        /** a step ({@link DebugSession#stepOver}, {@link DebugSession#stepInto}, {@link DebugSession#stepOut}) completed */
        STEP,
        /** {@link DebugSession#pause()} was requested */
        PAUSE,
        /** an error was not caught: the thread stopped before its frames are unwound */
        ERROR
    }
}
