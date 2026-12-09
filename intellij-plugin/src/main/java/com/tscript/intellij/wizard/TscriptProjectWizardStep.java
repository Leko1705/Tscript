package com.tscript.intellij.wizard;

import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.ide.wizard.AbstractNewProjectWizardStep;
import com.intellij.ide.wizard.NewProjectWizardBaseData;
import com.intellij.ide.wizard.NewProjectWizardStep;
import com.intellij.ide.wizard.UIWizardUtil;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleType;
import com.intellij.openapi.module.ModuleTypeManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ContentEntry;
import com.intellij.openapi.roots.ModuleRootModificationUtil;
import com.intellij.openapi.startup.StartupManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.intellij.run.TscriptRunConfiguration;
import com.tscript.intellij.run.TscriptRunConfigurationType;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/** Creates the files, the module, and the run configuration of a new Tscript project. */
public class TscriptProjectWizardStep extends AbstractNewProjectWizardStep {

    private static final Logger LOG = Logger.getInstance(TscriptProjectWizardStep.class);

    /** the module type of IntelliJ's empty projects: Tscript needs nothing language specific */
    private static final String GENERAL_MODULE = "GENERAL_MODULE";

    public TscriptProjectWizardStep(@NotNull NewProjectWizardStep parent) {
        super(parent);
    }

    @Override
    public void setupProject(@NotNull Project project) {
        NewProjectWizardBaseData base = NewProjectWizardBaseData.getBaseData(this);
        Path projectDir = base != null ? base.getProjectPath() : Path.of(project.getBasePath());
        try {
            TscriptProjectTemplate.create(projectDir);
        }
        catch (IOException e) {
            throw new UncheckedIOException("Can not create the Tscript project in " + projectDir, e);
        }
        VirtualFile dir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(projectDir);
        if (dir != null) dir.refresh(false, true);

        ModuleType<?> moduleType = ModuleTypeManager.getInstance().findByID(GENERAL_MODULE);
        Module module = UIWizardUtil.setupProjectFromBuilder(this, project, moduleType.createModuleBuilder());
        if (module != null && dir != null) excludeOutput(module, dir);

        createRunConfiguration(project, projectDir);
        if (dir != null) openMainFile(project, dir);
    }

    /** The compiled modules are no sources. */
    private static void excludeOutput(Module module, VirtualFile dir) {
        String outUrl = dir.getUrl() + "/" + TscriptProjectTemplate.OUT_DIR;
        ModuleRootModificationUtil.updateModel(module, model -> {
            for (ContentEntry entry : model.getContentEntries()) {
                VirtualFile root = entry.getFile();
                if (root != null && VfsUtilCore.isAncestor(root, dir, false)) entry.addExcludeFolder(outUrl);
            }
        });
    }

    static void createRunConfiguration(@NotNull Project project, @NotNull Path projectDir) {
        RunManager runManager = RunManager.getInstance(project);
        RunnerAndConfigurationSettings settings = runManager.createConfiguration(
                TscriptProjectTemplate.MAIN_MODULE, TscriptRunConfigurationType.getInstance().getFactory());
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) settings.getConfiguration();
        configuration.setProjectFile(projectDir.resolve(TscriptProjectTemplate.PROJECT_FILE).toString());
        configuration.setWorkingDirectory(projectDir.toString());
        runManager.addConfiguration(settings);
        runManager.setSelectedConfiguration(settings);
    }

    private static void openMainFile(Project project, VirtualFile dir) {
        VirtualFile main = dir.findFileByRelativePath(TscriptProjectTemplate.MAIN_FILE);
        if (main == null) return;
        StartupManager.getInstance(project).runAfterOpened(() ->
                com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(() -> {
                    if (!project.isDisposed()) FileEditorManager.getInstance(project).openFile(main, true);
                }, project.getDisposed()));
        LOG.debug("created Tscript project in " + dir.getPath());
    }
}
