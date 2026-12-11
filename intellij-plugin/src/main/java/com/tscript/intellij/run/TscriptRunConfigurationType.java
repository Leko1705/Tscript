package com.tscript.intellij.run;

import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.ConfigurationTypeBase;
import com.intellij.execution.configurations.ConfigurationTypeUtil;
import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.openapi.components.BaseState;
import com.intellij.openapi.project.Project;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class TscriptRunConfigurationType extends ConfigurationTypeBase {

    public static final String ID = "TscriptRunConfiguration";

    public TscriptRunConfigurationType() {
        super(ID, "Tscript", "Runs a Tscript project (tscript.toml)", TscriptIcons.RUN_CONFIGURATION);
        addFactory(new Factory(this));
    }

    public static @NotNull TscriptRunConfigurationType getInstance() {
        return ConfigurationTypeUtil.findConfigurationType(TscriptRunConfigurationType.class);
    }

    public @NotNull ConfigurationFactory getFactory() {
        return getConfigurationFactories()[0];
    }

    static final class Factory extends ConfigurationFactory {
        Factory(TscriptRunConfigurationType type) {
            super(type);
        }

        @Override
        public @NotNull String getId() {
            return ID;
        }

        @Override
        public @NotNull RunConfiguration createTemplateConfiguration(@NotNull Project project) {
            return new TscriptRunConfiguration(project, this, "Tscript");
        }

        @Override
        public @Nullable Class<? extends BaseState> getOptionsClass() {
            return TscriptRunConfigurationOptions.class;
        }
    }
}
