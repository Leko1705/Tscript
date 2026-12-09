package com.tscript.intellij.debugger;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiFileFactory;
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProviderBase;
import com.tscript.intellij.lang.TscriptFileType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tscript editors for debugger expressions (Evaluate, Watches, breakpoint conditions):
 * highlighted as Tscript, but without errors and inspections, since a bare expression
 * is not a valid Tscript file and its names are those of the stopped frame.
 */
public class TscriptDebuggerEditorsProvider extends XDebuggerEditorsProviderBase {

    public static final TscriptDebuggerEditorsProvider INSTANCE = new TscriptDebuggerEditorsProvider();

    private static final Key<Boolean> FRAGMENT = Key.create("tscript.debugger.fragment");

    @Override
    public @NotNull FileType getFileType() {
        return TscriptFileType.INSTANCE;
    }

    @Override
    protected PsiFile createExpressionCodeFragment(@NotNull Project project, @NotNull String text,
                                                   @Nullable PsiElement context, boolean isPhysical) {
        PsiFile file = PsiFileFactory.getInstance(project)
                .createFileFromText("fragment.tscript", TscriptFileType.INSTANCE, text, System.currentTimeMillis(), isPhysical);
        file.putUserData(FRAGMENT, Boolean.TRUE);
        return file;
    }

    /** Whether the file is the text of a debugger expression: no errors are reported in it. */
    public static boolean isDebuggerFragment(@Nullable PsiFile file) {
        if (file == null) return false;
        if (file.getUserData(FRAGMENT) != null) return true;
        PsiFile original = file.getOriginalFile();
        return original != file && original.getUserData(FRAGMENT) != null;
    }
}
