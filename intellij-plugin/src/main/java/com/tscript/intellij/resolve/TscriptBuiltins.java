package com.tscript.intellij.resolve;

import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.testFramework.LightVirtualFile;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The builtin functions and types of the Tscript runtime, described as a (read only) Tscript
 * source file. References to builtins resolve into this file, which gives navigation,
 * documentation and completion for them.
 */
@Service(Service.Level.PROJECT)
public final class TscriptBuiltins {

    private static final Logger LOG = Logger.getInstance(TscriptBuiltins.class);
    public static final String FILE_NAME = "builtins.tscript";

    private final Project project;
    private volatile LightVirtualFile virtualFile;

    public TscriptBuiltins(@NotNull Project project) {
        this.project = project;
    }

    public static @Nullable TscriptFile getFile(@NotNull Project project) {
        if (project.isDisposed()) return null;
        return project.getService(TscriptBuiltins.class).getFile();
    }

    public static boolean isBuiltinsFile(@Nullable PsiFile file) {
        return file != null && file.getVirtualFile() != null && file.getVirtualFile().getUserData(BUILTINS_KEY) != null;
    }

    private static final com.intellij.openapi.util.Key<Boolean> BUILTINS_KEY = com.intellij.openapi.util.Key.create("tscript.builtins");

    private @Nullable TscriptFile getFile() {
        LightVirtualFile file = virtualFile;
        if (file == null) {
            synchronized (this) {
                file = virtualFile;
                if (file == null) {
                    file = new LightVirtualFile(FILE_NAME, TscriptFileType.INSTANCE, loadText());
                    file.setWritable(false);
                    file.putUserData(BUILTINS_KEY, Boolean.TRUE);
                    virtualFile = file;
                }
            }
        }
        PsiFile psi = PsiManager.getInstance(project).findFile(file);
        return psi instanceof TscriptFile tscriptFile ? tscriptFile : null;
    }

    private static String loadText() {
        try (InputStream in = TscriptBuiltins.class.getResourceAsStream("/builtins/" + FILE_NAME)) {
            if (in == null) return "";
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e) {
            LOG.warn("Can not load Tscript builtins", e);
            return "";
        }
    }
}
