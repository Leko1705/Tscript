package com.tscript.projectfile;

import java.nio.file.Path;

public class InvalidProjectFileException extends RuntimeException {

    private final Path file;
    private final int line;

    public InvalidProjectFileException(String msg, Exception cause) {
        this(msg, cause, null, -1);
    }

    /**
     * @param file the project file with the error (the project's or a dependency's), or null
     * @param line the line of the error in it (from 1), or -1
     */
    public InvalidProjectFileException(String msg, Exception cause, Path file, int line) {
        super(msg, cause);
        this.file = file;
        this.line = line;
    }

    /** The project file with the error (the project's or a dependency's), or null if unknown. */
    public Path getFile() {
        return file;
    }

    /** The line of the error in {@link #getFile()} (from 1), or -1 if unknown. */
    public int getLine() {
        return line;
    }

    /** The message without the file and the line. */
    public String getDescription() {
        String message = getMessage();
        if (file == null || message == null || !message.startsWith(file.toString())) return message;
        String rest = message.substring(file.toString().length());
        if (line > 0 && rest.startsWith(" (line " + line + ")")) rest = rest.substring((" (line " + line + ")").length());
        return rest.startsWith(": ") ? rest.substring(2) : rest;
    }
}
