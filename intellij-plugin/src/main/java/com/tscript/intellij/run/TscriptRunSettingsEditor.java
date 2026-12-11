package com.tscript.intellij.run;

import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.options.SettingsEditor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.ui.RawCommandLineEditor;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

public class TscriptRunSettingsEditor extends SettingsEditor<TscriptRunConfiguration> {

    private final TextFieldWithBrowseButton projectFile = new TextFieldWithBrowseButton();
    private final TextFieldWithBrowseButton workingDirectory = new TextFieldWithBrowseButton();
    private final TextFieldWithBrowseButton jrePath = new TextFieldWithBrowseButton();
    private final RawCommandLineEditor vmOptions = new RawCommandLineEditor();
    private final JBTextField additionalClasspath = new JBTextField();
    private final JBCheckBox commandLineDebugger = new JBCheckBox("Attach the command line debugger (-d)");
    private final JPanel panel;

    public TscriptRunSettingsEditor(@NotNull Project project) {
        FileChooserDescriptor projectFileDescriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                .withFileFilter(com.tscript.intellij.project.TscriptProjectFiles::isProjectFile)
                .withTitle("Select Tscript Project File");
        projectFile.addBrowseFolderListener(project, projectFileDescriptor);
        workingDirectory.addBrowseFolderListener(project, FileChooserDescriptorFactory.createSingleFolderDescriptor()
                .withTitle("Select Working Directory"));
        jrePath.addBrowseFolderListener(project, FileChooserDescriptorFactory.createSingleFolderDescriptor()
                .withTitle("Select Java Home"));
        jrePath.getTextField().setToolTipText("Leave empty to use the Java runtime of the IDE");
        workingDirectory.getTextField().setToolTipText("The working directory of the program. Paths of a .tsrt file are relative to it,"
                + " those of a tscript.toml to its own directory. Leave empty to use the project directory.");
        additionalClasspath.getEmptyText().setText("Class path of your own native function implementations");

        panel = FormBuilder.createFormBuilder()
                .addLabeledComponent("Project file (tscript.toml):", projectFile)
                .addLabeledComponent("Working directory:", workingDirectory)
                .addLabeledComponent("Java home:", jrePath)
                .addLabeledComponent("VM options:", vmOptions)
                .addLabeledComponent("Additional class path:", additionalClasspath)
                .addComponent(commandLineDebugger)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();
    }

    @Override
    protected void resetEditorFrom(@NotNull TscriptRunConfiguration configuration) {
        projectFile.setText(configuration.getProjectFile());
        workingDirectory.setText(configuration.getWorkingDirectory());
        jrePath.setText(configuration.getJrePath());
        vmOptions.setText(configuration.getVmOptions());
        additionalClasspath.setText(configuration.getAdditionalClasspath());
        commandLineDebugger.setSelected(configuration.isCommandLineDebugger());
    }

    @Override
    protected void applyEditorTo(@NotNull TscriptRunConfiguration configuration) {
        configuration.setProjectFile(projectFile.getText().trim());
        configuration.setWorkingDirectory(workingDirectory.getText().trim());
        configuration.setJrePath(jrePath.getText().trim());
        configuration.setVmOptions(vmOptions.getText());
        configuration.setAdditionalClasspath(additionalClasspath.getText().trim());
        configuration.setCommandLineDebugger(commandLineDebugger.isSelected());
    }

    @Override
    protected @NotNull JComponent createEditor() {
        return panel;
    }
}
