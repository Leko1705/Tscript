package com.tscript.intellij.web;

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.project.Project;
import com.intellij.util.ui.FormBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

/** Settings | Languages &amp; Frameworks | Tscript: the web-tscript mode. */
public class TscriptWebModeConfigurable implements Configurable {

    private final Project project;
    private JCheckBox enabled;
    private JCheckBox warnUnquotedKeys;

    public TscriptWebModeConfigurable(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public String getDisplayName() {
        return "Tscript";
    }

    @Override
    public @Nullable JComponent createComponent() {
        enabled = new JCheckBox("web-tscript mode: mark features the reference implementation (web-tscript) does not support");
        warnUnquotedKeys = new JCheckBox("Warn about unquoted dictionary keys ({a: 1}) in web-tscript mode");
        reset();
        return FormBuilder.createFormBuilder()
                .addComponent(enabled)
                .addComponent(warnUnquotedKeys)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();
    }

    @Override
    public boolean isModified() {
        TscriptWebModeSettings settings = TscriptWebModeSettings.getInstance(project);
        return enabled.isSelected() != settings.isEnabled() || warnUnquotedKeys.isSelected() != settings.isWarnUnquotedKeys();
    }

    @Override
    public void apply() {
        TscriptWebModeSettings settings = TscriptWebModeSettings.getInstance(project);
        settings.setEnabled(enabled.isSelected());
        settings.setWarnUnquotedKeys(warnUnquotedKeys.isSelected());
        DaemonCodeAnalyzer.getInstance(project).restart();
    }

    @Override
    public void reset() {
        TscriptWebModeSettings settings = TscriptWebModeSettings.getInstance(project);
        enabled.setSelected(settings.isEnabled());
        warnUnquotedKeys.setSelected(settings.isWarnUnquotedKeys());
    }
}
