package com.tscript.pkg;

/** A package can not be resolved, downloaded or installed; the message is for the user. */
public class PackageException extends Exception {

    public PackageException(String message) {
        super(message);
    }

    public PackageException(String message, Throwable cause) {
        super(message, cause);
    }
}
