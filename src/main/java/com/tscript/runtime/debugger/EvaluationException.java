package com.tscript.runtime.debugger;

/** An expression could not be compiled, or its evaluation raised a Tscript error. */
public class EvaluationException extends Exception {

    public EvaluationException(String message) {
        super(message);
    }
}
