package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.*;
import java.util.List;

/**
 * A native function of a tdk module that gives Tscript access to the host (files, processes,
 * sockets, ...). It does only what Tscript can not do itself; the logic around it is
 * written in Tscript. Failures become runtime errors (exceptions in Tscript) worded without
 * Java names, e.g. {@code files.readText: no such file or directory: notes.txt}.
 */
public final class HostFunction extends NativeFunction {

    /** The work of a host function; it may fail with an {@link IOException} or a {@link Failure}. */
    @FunctionalInterface
    public interface Body {
        TObject call(Environment env, List<TObject> arguments) throws IOException, InterruptedException;
    }

    /** A failure with a message for the user. */
    public static final class Failure extends RuntimeException {
        public Failure(String message) {
            super(message);
        }
    }

    private final String qualifiedName;
    private final String name;
    private final Body body;

    /**
     * @param module the tdk module, for the messages
     * @param name the name of the Tscript declaration
     */
    public HostFunction(String module, String name, Body body) {
        this.qualifiedName = module + "." + name;
        this.name = name;
        this.body = body;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public TObject evaluate(Environment env, List<TObject> arguments) {
        try {
            TObject result = body.call(env, arguments);
            return result == null ? Null.INSTANCE : result;
        }
        catch (Failure e) {
            env.reportRuntimeError(qualifiedName + ": " + e.getMessage());
        }
        catch (IOException e) {
            env.reportRuntimeError(qualifiedName + ": " + describe(e));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            env.reportRuntimeError(qualifiedName + ": interrupted");
        }
        catch (SecurityException e) {
            env.reportRuntimeError(qualifiedName + ": not allowed");
        }
        return null;
    }

    /** The reason of a failure of the host, without Java names. */
    public static String describe(IOException e) {
        if (e instanceof NoSuchFileException f) return "no such file or directory: " + f.getFile();
        if (e instanceof AccessDeniedException f) return "permission denied: " + f.getFile();
        if (e instanceof FileAlreadyExistsException f) return "already exists: " + f.getFile();
        if (e instanceof DirectoryNotEmptyException f) return "the directory is not empty: " + f.getFile();
        if (e instanceof NotDirectoryException f) return "not a directory: " + f.getFile();
        if (e instanceof UnknownHostException) return "unknown host: " + e.getMessage();
        if (e instanceof ConnectException) return "connection refused";
        if (e instanceof SocketTimeoutException) return "timed out";
        if (e instanceof FileSystemException f && f.getReason() != null) return f.getReason() + ": " + f.getFile();
        return e.getMessage() != null ? e.getMessage() : "input/output error";
    }

    // ------------------------------------------------------------------ arguments

    public static String string(List<TObject> arguments, int index, String parameter) {
        if (arguments.get(index) instanceof TString s) return s.getValue();
        throw new Failure(parameter + " must be a String; got " + arguments.get(index).getType().getName());
    }

    public static int integer(List<TObject> arguments, int index, String parameter) {
        if (arguments.get(index) instanceof TInteger i) return i.getValue();
        throw new Failure(parameter + " must be an Integer; got " + arguments.get(index).getType().getName());
    }

    public static boolean isNull(List<TObject> arguments, int index) {
        return arguments.get(index) == Null.INSTANCE;
    }
}
