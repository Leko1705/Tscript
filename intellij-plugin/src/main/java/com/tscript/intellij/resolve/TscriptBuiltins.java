package com.tscript.intellij.resolve;

import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.testFramework.LightVirtualFile;
import com.tscript.intellij.lang.TscriptFileType;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.runtime.tni.Prelude;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The builtin functions and types of the Tscript runtime: the runtime's prelude
 * ({@link Prelude#RESOURCE}), which declares every native function with its parameters in
 * Tscript. It is read from the bundled runtime, so the IDE always describes exactly the
 * builtins of the runtime it runs programs with. References to builtins resolve into this
 * (read only) file, which gives navigation, documentation and completion for them.
 */
@Service(Service.Level.PROJECT)
public final class TscriptBuiltins {

    private static final Logger LOG = Logger.getInstance(TscriptBuiltins.class);
    public static final String FILE_NAME = "prelude.tscript";

    private final Project project;
    private volatile LightVirtualFile virtualFile;

    public TscriptBuiltins(@NotNull Project project) {
        this.project = project;
    }

    public static @Nullable TscriptFile getFile(@NotNull Project project) {
        if (project.isDisposed()) return null;
        return project.getService(TscriptBuiltins.class).getFile();
    }

    /**
     * Whether the file is the prelude: the builtins file of the IDE or the source of the
     * prelude itself (in the Tscript repository). The prelude declares native classes and
     * has no module declaration, which is only allowed there.
     */
    public static boolean isBuiltinsFile(@Nullable PsiFile file) {
        if (file == null) return false;
        return isBuiltinsFile(file.getOriginalFile().getVirtualFile());
    }

    /** Whether the file is the prelude (the declarations of the builtins). */
    public static boolean isBuiltinsFile(@Nullable VirtualFile virtualFile) {
        if (virtualFile == null) return false;
        return virtualFile.getUserData(BUILTINS_KEY) != null || virtualFile.getPath().endsWith("/" + Prelude.RESOURCE);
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
        try (InputStream in = Prelude.class.getClassLoader().getResourceAsStream(Prelude.RESOURCE)) {
            if (in == null) return "";
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e) {
            LOG.warn("Can not load Tscript builtins", e);
            return "";
        }
    }
}
