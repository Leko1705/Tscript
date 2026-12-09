package com.tscript.intellij.wizard;

import com.intellij.ide.util.projectWizard.WizardContext;
import com.intellij.ide.wizard.GeneratorNewProjectWizard;
import com.intellij.ide.wizard.GitNewProjectWizardStep;
import com.intellij.ide.wizard.NewProjectWizardBaseStep;
import com.intellij.ide.wizard.NewProjectWizardChainStep;
import com.intellij.ide.wizard.NewProjectWizardStep;
import com.intellij.ide.wizard.RootNewProjectWizardStep;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;

/** "New Project | Tscript": a project with a project file, a main module and a run configuration. */
public class TscriptNewProjectWizard implements GeneratorNewProjectWizard {

    @Override
    public @NotNull String getId() {
        return "Tscript";
    }

    @Override
    public @NotNull String getName() {
        return "Tscript";
    }

    @Override
    public @NotNull Icon getIcon() {
        return TscriptIcons.FILE;
    }

    @Override
    public @NotNull String getDescription() {
        return "A Tscript project with a project file, a main module and a run configuration. "
                + "The Tscript Development Kit is provided by the IDE.";
    }

    @Override
    public @NotNull NewProjectWizardStep createStep(@NotNull WizardContext context) {
        NewProjectWizardChainStep<NewProjectWizardBaseStep> base =
                NewProjectWizardChainStep.Companion.nextStep(new RootNewProjectWizardStep(context), NewProjectWizardBaseStep::new);
        return base.nextStep(GitNewProjectWizardStep::new).nextStep(TscriptProjectWizardStep::new);
    }
}
