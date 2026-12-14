package com.tscript.intellij.project;

import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo;
import com.intellij.codeInspection.LocalQuickFix;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.tscript.library.TscriptLibraries;
import com.tscript.pkg.ProjectEditor;
import org.jetbrains.annotations.NotNull;
import org.tomlj.Toml;

import java.nio.file.Path;

/**
 * Adds a dependency to [dependencies] of the {@code tscript.toml} of the project, as
 * {@code tscript install <name>} does, and installs the packages of the project.
 */
public class TscriptAddDependencyFix implements LocalQuickFix {

    private final Path projectFile;
    private final String name;
    private final String value;

    public TscriptAddDependencyFix(@NotNull Path projectFile, @NotNull TscriptProjectDependencies.Dependency dependency) {
        this.projectFile = projectFile;
        this.name = dependency.name();
        this.value = dependency.value();
    }

    @Override
    public @NotNull String getName() {
        return "Add '" + name + " = " + value + "' to " + com.tscript.projectfile.ProjectFile.FILE_NAME
                + (TscriptLibraries.home() != null ? " and install it" : "");
    }

    @Override
    public @NotNull String getFamilyName() {
        return "Add the package to [dependencies]";
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    public @NotNull IntentionPreviewInfo generatePreview(@NotNull Project project, @NotNull ProblemDescriptor previewDescriptor) {
        return new IntentionPreviewInfo.Html("Adds <code>" + name + " = " + value.replace("<", "&lt;") + "</code> to [dependencies] of "
                + com.tscript.projectfile.ProjectFile.FILE_NAME + " and installs the packages of the project (tscript install).");
    }

    @Override
    public void applyFix(@NotNull Project project, @NotNull ProblemDescriptor descriptor) {
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(projectFile);
        Document document = file == null ? null : FileDocumentManager.getInstance().getDocument(file);
        if (document == null || !file.isWritable()) {
            notify(project, "Can not change " + projectFile + ".");
            return;
        }
        String changed = ProjectEditor.setDependency(document.getText(), name, value);
        if (Toml.parse(changed).hasErrors()) {
            notify(project, "Can not add '" + name + "' to " + projectFile + ": the file is no valid TOML.");
            return;
        }
        WriteCommandAction.runWriteCommandAction(project, "Add Dependency '" + name + "'", null,
                () -> document.setText(changed));
        FileDocumentManager.getInstance().saveDocument(document); // the package manager reads it from disk
        if (TscriptLibraries.home() != null) TscriptInstallPackagesFix.install(project, projectFile);
    }

    private static void notify(@NotNull Project project, @NotNull String message) {
        NotificationGroupManager.getInstance().getNotificationGroup("Tscript")
                .createNotification("Tscript packages", message, NotificationType.ERROR)
                .notify(project);
    }
}
