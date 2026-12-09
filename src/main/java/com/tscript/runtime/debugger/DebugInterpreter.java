package com.tscript.runtime.debugger;

import com.tscript.runtime.core.Interpreter;
import com.tscript.runtime.core.InterpreterDecorator;
import com.tscript.runtime.typing.TObject;

import java.util.Objects;

/**
 * The interpreter of a thread in debug mode: reports new lines and uncaught errors to the
 * {@link DebugController}, which decides whether the thread stops.
 */
public class DebugInterpreter extends InterpreterDecorator {

    private final DebugController controller;

    public DebugInterpreter(Interpreter interpreter, DebugController controller) {
        super(interpreter);
        this.controller = Objects.requireNonNull(controller);
    }

    @Override
    public void newLine(int line) {
        super.newLine(line);
        controller.onNewLine(getCurrentThread(), line);
    }

    @Override
    public void onUncaughtError(TObject error) {
        controller.onUncaughtError(getCurrentThread(), error);
        super.onUncaughtError(error);
    }
}
