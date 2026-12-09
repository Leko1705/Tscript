package com.tscript.intellij.actions;

import com.intellij.ide.actions.CreateFileFromTemplateAction;
import com.intellij.ide.actions.CreateFileFromTemplateDialog;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiDirectory;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

public class CreateTscriptFileAction extends CreateFileFromTemplateAction implements DumbAware {

    public static final String FILE_TEMPLATE = "Tscript File";
    public static final String PROJECT_TEMPLATE = "Tscript Project File";

    public CreateTscriptFileAction() {
        super("Tscript File", "Creates a new Tscript file", TscriptIcons.FILE);
    }

    @Override
    protected void buildDialog(@NotNull Project project, @NotNull PsiDirectory directory, CreateFileFromTemplateDialog.@NotNull Builder builder) {
        builder.setTitle("New Tscript File")
                .addKind("Tscript file", TscriptIcons.FILE, FILE_TEMPLATE)
                .addKind("Tscript project file (.tsrt)", TscriptIcons.PROJECT_FILE, PROJECT_TEMPLATE);
    }

    @Override
    protected @NotNull String getActionName(PsiDirectory directory, @NotNull String newName, String templateName) {
        return "Create Tscript File " + newName;
    }
}
