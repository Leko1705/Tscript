package com.tscript.intellij.run;

import com.intellij.execution.actions.ConfigurationContext;
import com.intellij.execution.actions.LazyRunConfigurationProducer;
import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.util.Ref;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.tscript.intellij.project.TsrtCommand;
import com.tscript.intellij.project.TsrtFileType;
import com.tscript.intellij.project.TsrtParserDefinition;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Collection;

/** Creates run configurations from project files and from Tscript files that are run by a project file. */
public class TscriptRunConfigurationProducer extends LazyRunConfigurationProducer<TscriptRunConfiguration> {

    @Override
    public @NotNull ConfigurationFactory getConfigurationFactory() {
        return TscriptRunConfigurationType.getInstance().getFactory();
    }

    @Override
    protected boolean setupConfigurationFromContext(@NotNull TscriptRunConfiguration configuration, @NotNull ConfigurationContext context,
                                                    @NotNull Ref<PsiElement> sourceElement) {
        VirtualFile projectFile = findProjectFile(context);
        if (projectFile == null) return false;
        Project project = context.getProject();
        configuration.setProjectFile(relativize(project, projectFile));
        String name = FileUtil.getNameWithoutExtension(projectFile.getName());
        PsiFile file = context.getPsiLocation() == null ? null : context.getPsiLocation().getContainingFile();
        if (file instanceof TscriptFile tscriptFile && tscriptFile.getModuleName() != null) name = tscriptFile.getModuleName();
        configuration.setName(name);
        return true;
    }

    @Override
    public boolean isConfigurationFromContext(@NotNull TscriptRunConfiguration configuration, @NotNull ConfigurationContext context) {
        VirtualFile projectFile = findProjectFile(context);
        if (projectFile == null) return false;
        File configured = configuration.getProjectFileAsFile();
        return configured != null && FileUtil.filesEqual(configured, new File(projectFile.getPath()));
    }

    private static @Nullable VirtualFile findProjectFile(ConfigurationContext context) {
        PsiElement location = context.getPsiLocation();
        if (location == null) return null;
        PsiFile file = location.getContainingFile();
        if (file == null || file.getVirtualFile() == null) return null;
        if (file.getFileType() == TsrtFileType.INSTANCE) return file.getVirtualFile();
        if (file instanceof TscriptFile tscriptFile) return findProjectFileFor(tscriptFile);
        return null;
    }

    /**
     * The project file that runs the given module ('run <module>'), or the nearest project file in
     * the directory of the file or one of its parent directories.
     */
    public static @Nullable VirtualFile findProjectFileFor(@NotNull TscriptFile file) {
        VirtualFile running = findProjectFileRunning(file);
        if (running != null) return running;
        if (file.getModuleName() == null) return null;
        Project project = file.getProject();
        PsiManager manager = PsiManager.getInstance(project);
        VirtualFile directory = file.getVirtualFile() == null ? null : file.getVirtualFile().getParent();
        VirtualFile base = ProjectUtil.guessProjectDir(project);
        while (directory != null) {
            for (VirtualFile child : directory.getChildren()) {
                if (TsrtFileType.EXTENSION.equals(child.getExtension()) && child.isValid() && !child.isDirectory()) {
                    if (manager.findFile(child) instanceof TsrtParserDefinition.TsrtFile tsrt && tsrt.getValue(TsrtCommand.RUN) != null) {
                        return child;
                    }
                }
            }
            if (directory.equals(base)) break;
            directory = directory.getParent();
        }
        return null;
    }

    /** The project file that runs the module of the file ('run <module>'). */
    public static @Nullable VirtualFile findProjectFileRunning(@NotNull TscriptFile file) {
        String module = file.getModuleName();
        if (module == null) return null;
        Project project = file.getProject();
        Collection<VirtualFile> projectFiles = FilenameIndex.getAllFilesByExt(project, TsrtFileType.EXTENSION,
                GlobalSearchScope.projectScope(project));
        PsiManager manager = PsiManager.getInstance(project);
        for (VirtualFile candidate : projectFiles) {
            if (manager.findFile(candidate) instanceof TsrtParserDefinition.TsrtFile tsrt
                    && module.equals(tsrt.getValue(TsrtCommand.RUN))) {
                return candidate;
            }
        }
        return null;
    }

    private static String relativize(Project project, VirtualFile file) {
        VirtualFile base = ProjectUtil.guessProjectDir(project);
        if (base != null) {
            String relative = VfsUtilCore.getRelativePath(file, base);
            if (relative != null) return relative;
        }
        return file.getPath();
    }
}
