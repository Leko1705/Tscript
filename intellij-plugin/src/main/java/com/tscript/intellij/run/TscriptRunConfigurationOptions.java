package com.tscript.intellij.run;

import com.intellij.execution.configurations.LocatableRunConfigurationOptions;
import com.intellij.openapi.components.StoredProperty;

public class TscriptRunConfigurationOptions extends LocatableRunConfigurationOptions {

    private final StoredProperty<String> projectFile = string("").provideDelegate(this, "projectFile");
    private final StoredProperty<String> workingDirectory = string("").provideDelegate(this, "workingDirectory");
    private final StoredProperty<String> jrePath = string("").provideDelegate(this, "jrePath");
    private final StoredProperty<String> vmOptions = string("").provideDelegate(this, "vmOptions");
    private final StoredProperty<String> additionalClasspath = string("").provideDelegate(this, "additionalClasspath");
    private final StoredProperty<Boolean> commandLineDebugger = property(false).provideDelegate(this, "commandLineDebugger");

    public String getProjectFile() {
        return projectFile.getValue(this);
    }

    public void setProjectFile(String value) {
        projectFile.setValue(this, value);
    }

    public String getWorkingDirectory() {
        return workingDirectory.getValue(this);
    }

    public void setWorkingDirectory(String value) {
        workingDirectory.setValue(this, value);
    }

    public String getJrePath() {
        return jrePath.getValue(this);
    }

    public void setJrePath(String value) {
        jrePath.setValue(this, value);
    }

    public String getVmOptions() {
        return vmOptions.getValue(this);
    }

    public void setVmOptions(String value) {
        vmOptions.setValue(this, value);
    }

    public String getAdditionalClasspath() {
        return additionalClasspath.getValue(this);
    }

    public void setAdditionalClasspath(String value) {
        additionalClasspath.setValue(this, value);
    }

    public boolean isCommandLineDebugger() {
        return commandLineDebugger.getValue(this);
    }

    public void setCommandLineDebugger(boolean value) {
        commandLineDebugger.setValue(this, value);
    }
}
