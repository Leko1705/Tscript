package com.tscript.library;

/** A library root is set up wrongly, e.g. it has a module twice. */
public class LibraryException extends RuntimeException {

    public LibraryException(String message) {
        super(message);
    }

    public LibraryException(String message, Throwable cause) {
        super(message, cause);
    }
}
