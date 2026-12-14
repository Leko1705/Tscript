package com.tscript.intellij.project;

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.PackageException;
import com.tscript.pkg.PackageManager;
import com.tscript.pkg.ProjectPackages;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Quick fix of a dependency that is not installed (or not in the required version): installs the
 * packages of the project as {@code tscript install} does, in the background, into
 * {@code <project>/.tscript/packages}, and writes its {@code tscript.lock}.
 */
public class TscriptInstallPackagesFix implements IntentionAction, com.intellij.codeInspection.LocalQuickFix {

    private final Path projectFile;

    public TscriptInstallPackagesFix(@NotNull Path projectFile) {
        this.projectFile = projectFile;
    }

    @Override
    public @NotNull String getText() {
        return "Install the packages of the project (tscript install)";
    }

    @Override
    public @NotNull String getName() {
        return getText();
    }

    @Override
    public void applyFix(@NotNull Project project, @NotNull com.intellij.codeInspection.ProblemDescriptor descriptor) {
        FileDocumentManager.getInstance().saveAllDocuments();
        install(project, projectFile);
    }

    @Override
    public @NotNull com.intellij.codeInsight.intention.preview.IntentionPreviewInfo generatePreview(
            @NotNull Project project, @NotNull com.intellij.codeInspection.ProblemDescriptor previewDescriptor) {
        return new com.intellij.codeInsight.intention.preview.IntentionPreviewInfo.Html(
                "Installs the packages of the project into .tscript/packages (tscript install).");
    }

    @Override
    public @NotNull String getFamilyName() {
        return "Tscript packages";
    }

    @Override
    public boolean isAvailable(@NotNull Project project, Editor editor, PsiFile file) {
        return TscriptLibraries.home() != null;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    public void invoke(@NotNull Project project, Editor editor, PsiFile file) {
        FileDocumentManager.getInstance().saveAllDocuments(); // the package manager reads tscript.toml from disk
        install(project, projectFile);
    }

    /** Installs the packages of a project in the background and reports the outcome. */
    public static void install(@NotNull Project project, @NotNull Path projectFile) {
        new Task.Backgroundable(project, "Installing Tscript packages", true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
                Path home = TscriptLibraries.home();
                PackageManager manager = ProjectPackages.manager(home, projectFile, TscriptRegistryCache.url(), out);
                String message;
                NotificationType type;
                try {
                    ProjectPackages.sync(manager, projectFile, List.of(), Set.of(), out);
                    String output = buffer.toString(StandardCharsets.UTF_8).strip();
                    message = output.isEmpty() ? "The packages of the project are installed." : output;
                    type = NotificationType.INFORMATION;
                }
                catch (PackageException | IOException e) {
                    message = e.getMessage();
                    type = NotificationType.ERROR;
                }
                finally {
                    manager.close();
                }
                // the IDE sees the new packages and checks the files again
                VirtualFile directory = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(projectFile.getParent());
                if (directory != null) directory.refresh(false, true);
                String text = message;
                NotificationType notificationType = type;
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (project.isDisposed()) return;
                    NotificationGroupManager.getInstance().getNotificationGroup("Tscript")
                            .createNotification("Tscript packages", text.replace("\n", "<br>"), notificationType)
                            .notify(project);
                    DaemonCodeAnalyzer.getInstance(project).restart();
                });
            }
        }.queue();
    }
}
