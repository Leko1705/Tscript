package com.tscript.intellij.actions;

import com.intellij.ide.actions.CreateFileFromTemplateAction;
import com.intellij.ide.actions.CreateFileFromTemplateDialog;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.ide.fileTemplates.FileTemplate;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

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
                .addKind("Tscript project file (tscript.toml)", TscriptIcons.PROJECT_FILE, PROJECT_TEMPLATE);
    }

    /**
     * A project file is always named tscript.toml, whatever name was entered. A name like {@code games/tetris} creates
     * the folders too (in a source directory, that file is the module {@code games.tetris}).
     */
    @Override
    protected PsiFile createFileFromTemplate(String name, FileTemplate template, PsiDirectory dir) {
        if (PROJECT_TEMPLATE.equals(template.getName())) return super.createFileFromTemplate("tscript", template, dir);
        List<String> parts = new ArrayList<>();
        for (String part : name.split("[/\\\\]")) if (!part.isEmpty()) parts.add(part);
        if (parts.isEmpty()) return null;
        String fileName = parts.remove(parts.size() - 1);
        if (fileName.endsWith(TscriptNewModules.EXTENSION)) fileName = fileName.substring(0, fileName.length() - TscriptNewModules.EXTENSION.length());
        return TscriptNewModules.create(dir.getProject(), dir, parts, fileName + TscriptNewModules.EXTENSION, template);
    }

    @Override
    protected @NotNull String getActionName(PsiDirectory directory, @NotNull String newName, String templateName) {
        return "Create Tscript File " + newName;
    }
}
