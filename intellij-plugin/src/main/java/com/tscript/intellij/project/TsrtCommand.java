package com.tscript.intellij.project;

import org.jetbrains.annotations.Nullable;

/** The commands of a project file, see {@code com.tscript.projectfile.ProjectFile}. */
public enum TsrtCommand {
    SRC("src", "Source directory. All .tscript files in it are compiled.", true, true),
    OUT("out", "Output directory for compiled files. It is cleared on every run.", true, false),
    RUN("run", "The module (name declared with 'module <name>;') that is executed on start.", false, false),
    INSPECTION("inspection", "Directory for human readable bytecode (inspection files).", true, false),
    ROOT("root", "Additional root directory in which the VM looks up imported modules.", true, true),
    PACKAGE("package", "Includes a directory, e.g. the tdk (its .tsrt files and source directories).", true, true),
    NATIVE("native", "Fully qualified Java class name of a native function implementation.", false, true),
    JIT("jit", "Enables ('on') or disables ('off') the JIT compiler.", false, false),
    CHECKSTYLE("checkstyle", "Enables ('on') or disables ('off', the default) the style checks of the reference implementation: indentation, braces and names.", false, false);

    public final String keyword;
    public final String description;
    public final boolean path;
    public final boolean repeatable;

    TsrtCommand(String keyword, String description, boolean path, boolean repeatable) {
        this.keyword = keyword;
        this.description = description;
        this.path = path;
        this.repeatable = repeatable;
    }

    public static @Nullable TsrtCommand of(@Nullable String keyword) {
        for (TsrtCommand command : values()) {
            if (command.keyword.equals(keyword)) return command;
        }
        return null;
    }
}
