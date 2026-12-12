package com.tscript.intellij.wizard;

import com.tscript.projectfile.ProjectTemplate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * The files of a new Tscript project: the same as {@code tscript init} creates, see
 * {@link ProjectTemplate} of the runtime.
 */
public final class TscriptProjectTemplate {

    public static final String PROJECT_FILE = ProjectTemplate.PROJECT_FILE;
    public static final String MAIN_MODULE = ProjectTemplate.MAIN_MODULE;
    public static final String MAIN_FILE = ProjectTemplate.MAIN_FILE;
    public static final String OUT_DIR = ProjectTemplate.OUT_DIR;

    private TscriptProjectTemplate() {
    }

    /** The files of a new project without a name. */
    public static @NotNull Map<String, String> files() {
        return ProjectTemplate.files();
    }

    /** The files of a new project (path relative to the project directory to content). */
    public static @NotNull Map<String, String> files(@Nullable String projectName) {
        return ProjectTemplate.files(projectName);
    }

    /** Writes the files of a new project into the directory; existing files are kept. */
    public static void create(@NotNull Path projectDir) throws IOException {
        ProjectTemplate.create(projectDir);
    }

    /** A valid package name for a project name, or null. */
    public static @Nullable String packageName(@Nullable String projectName) {
        return ProjectTemplate.packageName(projectName);
    }
}
