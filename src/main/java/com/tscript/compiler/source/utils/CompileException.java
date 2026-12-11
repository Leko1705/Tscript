package com.tscript.compiler.source.utils;

import com.tscript.compiler.impl.utils.Phase;

public class CompileException extends RuntimeException {

    public final String message;
    public final Location location;
    public final Phase phase;

    /** The file the error is located in if it is not the compiled file itself (an included file), else null. */
    public final String file;

    public CompileException(String msg, Location location, Phase phase){
        this(msg, location, phase, null);
    }

    public CompileException(String msg, Location location, Phase phase, String file){
        this(msg, location, phase, file != null ? file : location != null ? location.file() : null, 0);
    }

    private CompileException(String msg, Location location, Phase phase, String file, int unused){
        super(format(msg, location) + (file != null ? " in " + file : ""));
        this.message = msg;
        this.location = location;
        this.phase = phase;
        this.file = file;
    }

    private static String format(String msg, Location location){
        return msg + " (in line " + location.line() + ")";
    }

}
