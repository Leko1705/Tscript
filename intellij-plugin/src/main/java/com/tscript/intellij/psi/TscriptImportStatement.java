package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** {@code import a.b;} or {@code from a import b;} */
public class TscriptImportStatement extends TscriptPsiElement {

    public TscriptImportStatement(@NotNull ASTNode node) {
        super(node);
    }

    public boolean isFromImport() {
        return getElementType() == TscriptElementTypes.FROM_IMPORT_STMT;
    }

    public @NotNull List<TscriptPsiElement> getPaths() {
        List<TscriptPsiElement> result = new ArrayList<>();
        for (var child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptElementTypes.IMPORT_PATH) result.add((TscriptPsiElement) child);
        }
        return result;
    }

    /** All segments of the import, for from-imports the segments of both paths. */
    public @NotNull List<TscriptImportSegment> getAllSegments() {
        List<TscriptImportSegment> result = new ArrayList<>();
        for (TscriptPsiElement path : getPaths()) {
            result.addAll(path.childrenOfType(TscriptImportSegment.class));
        }
        return result;
    }

    /** The segment that introduces a name into the file scope (the last one). */
    public @Nullable TscriptImportSegment getImportedSegment() {
        List<TscriptImportSegment> segments = getAllSegments();
        if (segments.isEmpty()) return null;
        if (isFromImport() && getPaths().size() < 2) return null;
        return segments.get(segments.size() - 1);
    }
}
