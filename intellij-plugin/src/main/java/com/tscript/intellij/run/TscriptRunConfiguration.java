package com.tscript.intellij.run;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.Executor;
import com.intellij.execution.configurations.*;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.options.SettingsEditor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;

public class TscriptRunConfiguration extends LocatableConfigurationBase<TscriptRunConfigurationOptions> {

    protected TscriptRunConfiguration(@NotNull Project project, @NotNull ConfigurationFactory factory, @Nullable String name) {
        super(project, factory, name);
    }

    @Override
    protected @NotNull TscriptRunConfigurationOptions getOptions() {
        return (TscriptRunConfigurationOptions) super.getOptions();
    }

    public String getProjectFile() {
        return getOptions().getProjectFile();
    }

    public void setProjectFile(String value) {
        getOptions().setProjectFile(value);
    }

    public String getWorkingDirectory() {
        return getOptions().getWorkingDirectory();
    }

    public void setWorkingDirectory(String value) {
        getOptions().setWorkingDirectory(value);
    }

    public String getJrePath() {
        return getOptions().getJrePath();
    }

    public void setJrePath(String value) {
        getOptions().setJrePath(value);
    }

    public String getVmOptions() {
        return getOptions().getVmOptions();
    }

    public void setVmOptions(String value) {
        getOptions().setVmOptions(value);
    }

    public String getAdditionalClasspath() {
        return getOptions().getAdditionalClasspath();
    }

    public void setAdditionalClasspath(String value) {
        getOptions().setAdditionalClasspath(value);
    }

    public boolean isCommandLineDebugger() {
        return getOptions().isCommandLineDebugger();
    }

    public void setCommandLineDebugger(boolean value) {
        getOptions().setCommandLineDebugger(value);
    }

    /** The working directory, defaulting to the project directory. */
    public @Nullable String getEffectiveWorkingDirectory() {
        if (!StringUtil.isEmptyOrSpaces(getWorkingDirectory())) return getWorkingDirectory();
        VirtualFile base = ProjectUtil.guessProjectDir(getProject());
        return base == null ? null : base.getPath();
    }

    /** The absolute path of the project file. */
    public @Nullable File getProjectFileAsFile() {
        String path = getProjectFile();
        if (StringUtil.isEmptyOrSpaces(path)) return null;
        File file = new File(path);
        if (!file.isAbsolute()) {
            String workingDirectory = getEffectiveWorkingDirectory();
            if (workingDirectory != null) file = new File(workingDirectory, path);
        }
        return file;
    }

    @Override
    public void checkConfiguration() throws RuntimeConfigurationException {
        File projectFile = getProjectFileAsFile();
        if (projectFile == null) throw new RuntimeConfigurationError("No project file (tscript.toml) specified");
        if (!projectFile.isFile()) throw new RuntimeConfigurationError("Project file " + projectFile + " does not exist");
        String workingDirectory = getEffectiveWorkingDirectory();
        if (workingDirectory == null || !new File(workingDirectory).isDirectory()) {
            throw new RuntimeConfigurationError("Working directory does not exist");
        }
        if (!StringUtil.isEmptyOrSpaces(getJrePath()) && TscriptCommandLineState.findJavaExecutable(getJrePath()) == null) {
            throw new RuntimeConfigurationError("No java executable found in " + getJrePath());
        }
    }

    @Override
    public @NotNull SettingsEditor<? extends RunConfiguration> getConfigurationEditor() {
        return new TscriptRunSettingsEditor(getProject());
    }

    @Override
    public @Nullable RunProfileState getState(@NotNull Executor executor, @NotNull ExecutionEnvironment environment) throws ExecutionException {
        return new TscriptCommandLineState(this, environment);
    }

    @Override
    public @Nullable String suggestedName() {
        String path = getProjectFile();
        if (StringUtil.isEmptyOrSpaces(path)) return null;
        File file = new File(path);
        if (file.getName().equals(com.tscript.intellij.project.TscriptProjectFiles.FILE_NAME) && file.getAbsoluteFile().getParentFile() != null) {
            return file.getAbsoluteFile().getParentFile().getName();
        }
        return FileUtil.getNameWithoutExtension(file.getName());
    }
}
