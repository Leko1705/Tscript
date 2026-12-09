package com.tscript.runtime.debugger;

import java.util.List;
import java.util.Set;

/**
 * Controls and inspects a program running in debug mode.
 * <p>
 * Breakpoints, {@link #pause()} and {@link #terminate()} work at any time. Inspection
 * ({@link #getThreads()} and the methods after it) needs the program to be stopped
 * ({@link #isStopped()}) and throws {@link IllegalStateException} otherwise. Value ids
 * are valid until the program continues.
 */
public interface DebugSession {

    // ---- breakpoints

    /** Adds a breakpoint, or replaces the one at the same location and line. */
    void addBreakPoint(BreakPoint breakPoint);

    void removeBreakPoint(BreakPoint breakPoint);

    /** Replaces all breakpoints at the given location (module name or source file path). */
    void setBreakPoints(String location, Set<BreakPoint> breakPoints);

    Set<BreakPoint> getBreakPoints();

    /** Whether the program stops when an error is not caught (default: {@code true}). */
    void setStopOnUncaughtErrors(boolean stop);

    // ---- execution

    boolean isStopped();

    /** Continues all threads. */
    void resume();

    /** Continues until the given thread reaches the next line of the current function (or a caller). */
    void stepOver(long threadId);

    /** Continues until the given thread reaches the next line, also in called functions. */
    void stepInto(long threadId);

    /** Continues until the given thread returned from the current function. */
    void stepOut(long threadId);

    /** Stops the program at the next line any thread executes. */
    void pause();

    /** Ends the program. */
    void terminate();

    // ---- inspection (only while stopped)

    List<ThreadInfo> getThreads();

    /** The frames of the given thread, innermost first. */
    List<FrameInfo> getFrames(long threadId);

    /**
     * The variables of a frame: {@code this}, closures, the local variables visible at
     * the current line and the module (whose children are its global variables).
     */
    List<Variable> getVariables(long threadId, int frameIndex);

    /** The children of a value: fields, array elements, dictionary entries, ... */
    List<Variable> getChildren(int valueId);

    /**
     * Evaluates an expression in the scope of a frame: its local variables, closures,
     * {@code this} and the globals of its module are visible.
     */
    Value evaluate(long threadId, int frameIndex, String expression) throws EvaluationException;

    /** Assigns the value of an expression to a variable of a frame (see {@link #getVariables}). */
    Value setVariable(long threadId, int frameIndex, String name, String expression) throws EvaluationException;

    /** Assigns the value of an expression to a child (field or array element) of a value. */
    Value setChild(int valueId, String name, String expression) throws EvaluationException;


    record ThreadInfo(long id, String name, boolean stopped) {}

    /**
     * @param index the index to pass to {@link #getVariables}, {@link #evaluate}, ...
     * @param module the module of the frame's function, {@code null} for natives
     * @param sourceFile the module's source file, {@code null} if unknown
     * @param line the current line, {@code -1} for natives
     */
    record FrameInfo(int index, String name, String module, String sourceFile, int line, boolean isNative) {}

    /**
     * @param id the id to pass to {@link #getChildren(int)}; {@code 0} if the value has no children
     * @param type the name of the value's type
     * @param display the value as text
     */
    record Value(int id, String type, String display) {

        public boolean hasChildren() {
            return id != 0;
        }
    }

    record Variable(String name, Kind kind, Value value) {

        public enum Kind { THIS, CLOSURE, LOCAL, MODULE, GLOBAL, FIELD, ELEMENT, ENTRY }
    }
}
