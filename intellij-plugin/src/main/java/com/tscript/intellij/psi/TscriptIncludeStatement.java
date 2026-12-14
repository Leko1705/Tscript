package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceBase;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@code include "file";}: the declarations of the included file are part of the including
 * file. The file name is relative to the directory of the including file (the extension
 * {@code .tscript} may be left out), else it is searched in the library roots.
 */
public class TscriptIncludeStatement extends TscriptPsiElement {

    public TscriptIncludeStatement(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getFileNameElement() {
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptTokenTypes.STRING) return child;
        }
        return null;
    }

    public @Nullable String getFileName() {
        PsiElement element = getFileNameElement();
        if (element == null) return null;
        String text = element.getText();
        if (text.length() < 2 || !text.endsWith("\"")) return null;
        return text.substring(1, text.length() - 1);
    }

    public @Nullable TscriptFile resolveFile() {
        String name = getFileName();
        PsiFile containing = getContainingFile().getOriginalFile();
        VirtualFile file = containing.getVirtualFile();
        if (name == null || file == null || file.getParent() == null) return null;
        String path = name.replace('\\', '/');
        VirtualFile included = file.getParent().findFileByRelativePath(path);
        if ((included == null || included.isDirectory()) && !path.endsWith(".tscript")) {
            included = file.getParent().findFileByRelativePath(path + ".tscript");
        }
        if (included == null || included.isDirectory()) {
            // as the compiler: else in the library roots (TSCRIPT_HOME, TSCRIPT_PATH) and the tdk
            included = com.tscript.intellij.tdk.TscriptLibraryRoots.findInclude(path, file);
        }
        if (included == null || included.isDirectory()) return null;
        return PsiManager.getInstance(getProject()).findFile(included) instanceof TscriptFile tscriptFile ? tscriptFile : null;
    }

    @Override
    public PsiReference getReference() {
        PsiElement element = getFileNameElement();
        if (element == null || element.getTextLength() < 2) return null;
        TextRange range = TextRange.from(element.getStartOffsetInParent() + 1, Math.max(0, element.getTextLength() - 2));
        return new PsiReferenceBase<>(this, range, true) {
            @Override
            public @Nullable PsiElement resolve() {
                return resolveFile();
            }
        };
    }
}
