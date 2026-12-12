package com.tscript.intellij.actions;

import com.intellij.ide.actions.CreateFileFromTemplateAction;
import com.intellij.ide.actions.CreateFileFromTemplateDialog;
import com.intellij.ide.fileTemplates.FileTemplate;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.InputValidatorEx;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Creates a Tscript package: a folder with the package's own module {@code __init__.tscript}. A dotted name
 * ({@code games.levels}) creates nested packages; only the last one gets an {@code __init__.tscript}, the folders
 * on the way are created if they are missing.
 */
public class CreateTscriptPackageAction extends CreateFileFromTemplateAction implements DumbAware {

    public CreateTscriptPackageAction() {
        super("Tscript Package", "Creates a Tscript package: a folder with an __init__.tscript", TscriptIcons.PACKAGE);
    }

    @Override
    protected void buildDialog(@NotNull Project project, @NotNull PsiDirectory directory, CreateFileFromTemplateDialog.@NotNull Builder builder) {
        builder.setTitle("New Tscript Package")
                .addKind("Tscript package", TscriptIcons.PACKAGE, CreateTscriptFileAction.FILE_TEMPLATE)
                .setValidator(new Validator(directory));
    }

    @Override
    protected PsiFile createFileFromTemplate(String name, FileTemplate template, PsiDirectory dir) {
        List<String> packages = segments(name);
        return TscriptNewModules.create(dir.getProject(), dir, packages, TscriptNewModules.INIT + TscriptNewModules.EXTENSION, template,
                String.join(".", packages));
    }

    @Override
    protected @NotNull String getActionName(PsiDirectory directory, @NotNull String newName, String templateName) {
        return "Create Tscript Package " + newName;
    }

    private static @NotNull List<String> segments(@NotNull String name) {
        return Arrays.stream(name.trim().split("[./\\\\]", -1)).map(String::trim).toList();
    }

    /** Package names are names of modules (letters and '_'); a package may not exist already, and not as a file. */
    private static final class Validator implements InputValidatorEx {
        private final PsiDirectory directory;

        Validator(PsiDirectory directory) {
            this.directory = directory;
        }

        @Override
        public @Nullable String getErrorText(String inputString) {
            if (inputString == null || inputString.isBlank()) return null; // nothing entered yet: no error, but not ok
            List<String> segments = segments(inputString);
            VirtualFile folder = directory.getVirtualFile();
            for (String segment : segments) {
                if (!TscriptNewModules.isModuleSegment(segment)) {
                    return segment.isEmpty() ? "A package name must not have empty parts"
                            : "'" + segment + "' is no package name (letters, digits and '_', no keyword)";
                }
                VirtualFile module = folder == null ? null : folder.findChild(segment + TscriptNewModules.EXTENSION);
                if (module != null && !module.isDirectory()) {
                    return "'" + segment + TscriptNewModules.EXTENSION + "' exists: a package can not have the same name as a module";
                }
                folder = folder == null ? null : folder.findChild(segment);
                if (folder != null && !folder.isDirectory()) return "'" + segment + "' exists and is no folder";
            }
            if (folder != null && folder.findChild(TscriptNewModules.INIT + TscriptNewModules.EXTENSION) != null) {
                return "The package '" + String.join(".", segments) + "' exists already";
            }
            return null;
        }

        @Override
        public boolean checkInput(String inputString) {
            return inputString != null && !inputString.isBlank() && getErrorText(inputString) == null;
        }

        @Override
        public boolean canClose(String inputString) {
            return checkInput(inputString);
        }
    }
}
