package com.tscript.intellij.export;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.fileChooser.FileChooserFactory;
import com.intellij.openapi.fileChooser.FileSaverDescriptor;
import com.intellij.openapi.fileChooser.FileSaverDialog;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileWrapper;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.run.TscriptRunConfigurationProducer;
import com.tscript.intellij.tdk.TscriptTdk;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tools | Export Tscript Program as Runnable JAR: packages the program of a project file with the
 * Tscript runtime into a JAR that runs with {@code java -jar} (see {@link RunnableJarExporter}).
 */
public final class ExportRunnableJarAction extends AnAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(e.getProject() != null && findProjectFile(e) != null);
    }

    private static @Nullable VirtualFile findProjectFile(AnActionEvent e) {
        VirtualFile file = e.getData(CommonDataKeys.VIRTUAL_FILE);
        if (com.tscript.intellij.project.TscriptProjectFiles.isProjectFile(file)) return file;
        PsiFile psi = e.getData(CommonDataKeys.PSI_FILE);
        if (psi instanceof TscriptFile tscriptFile) return TscriptRunConfigurationProducer.findProjectFileFor(tscriptFile);
        return null;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        VirtualFile projectFile = findProjectFile(e);
        if (project == null || projectFile == null) return;
        FileDocumentManager.getInstance().saveAllDocuments();

        FileSaverDescriptor descriptor = new FileSaverDescriptor("Export Tscript Program",
                "The JAR runs the program with 'java -jar'", "jar");
        FileSaverDialog dialog = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project);
        VirtualFile baseDir = ProjectUtil.guessProjectDir(project);
        VirtualFileWrapper target = dialog.save(baseDir, (com.tscript.intellij.project.TscriptProjectFiles.isToml(projectFile) && projectFile.getParent() != null
                ? projectFile.getParent().getName() : projectFile.getNameWithoutExtension()) + ".jar");
        if (target == null) return;
        Path output = target.getFile().toPath();
        Path workingDirectory = baseDir != null ? Path.of(baseDir.getPath()) : Path.of(projectFile.getParent().getPath());

        new Task.Backgroundable(project, "Exporting Tscript program", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    List<Path> classpath = new ArrayList<>();
                    for (String entry : TscriptCommandLineState.runtimeClasspath().split(File.pathSeparator)) {
                        if (!entry.isBlank()) classpath.add(Path.of(entry));
                    }
                    Path tdk;
                    try {
                        tdk = TscriptTdk.getDirectory();
                    }
                    catch (UncheckedIOException ex) {
                        tdk = null;
                    }
                    RunnableJarExporter.export(Path.of(projectFile.getPath()), workingDirectory, classpath, tdk, output);
                    showNotification(project, "Exported to " + output + " (run it with: java -jar " + output.getFileName() + ")",
                            NotificationType.INFORMATION);
                }
                catch (IOException ex) {
                    showNotification(project, "Export failed: " + ex.getMessage(), NotificationType.ERROR);
                }
            }
        }.queue();
    }

    private static void showNotification(Project project, String message, NotificationType type) {
        NotificationGroupManager.getInstance().getNotificationGroup("Tscript")
                .createNotification(message, type).notify(project);
    }
}
