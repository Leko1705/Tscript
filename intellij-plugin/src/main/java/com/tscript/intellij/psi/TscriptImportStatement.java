package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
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

    /** All segments of the import, for from-imports the segments of all paths. */
    public @NotNull List<TscriptImportSegment> getAllSegments() {
        List<TscriptImportSegment> result = new ArrayList<>();
        for (TscriptPsiElement path : getPaths()) {
            result.addAll(path.childrenOfType(TscriptImportSegment.class));
        }
        return result;
    }

    /**
     * The full path of a segment: of {@code from a.b import c, d.e;} the segments of {@code a.b}
     * followed by those of the name the segment belongs to ({@code c} or {@code d.e}).
     */
    public @NotNull List<TscriptImportSegment> getPathOf(@NotNull TscriptImportSegment segment) {
        List<TscriptPsiElement> paths = getPaths();
        if (!isFromImport() || paths.isEmpty()) return getAllSegments();
        List<TscriptImportSegment> result = new ArrayList<>(paths.get(0).childrenOfType(TscriptImportSegment.class));
        PsiElement own = segment.getParent();
        if (own != paths.get(0) && own instanceof TscriptPsiElement path) {
            result.addAll(path.childrenOfType(TscriptImportSegment.class));
        }
        return result;
    }

    /**
     * The segments that introduce a name into the file scope: the last one of an import, the last
     * one of every imported name of a from-import.
     */
    public @NotNull List<TscriptImportSegment> getImportedSegments() {
        List<TscriptPsiElement> paths = getPaths();
        List<TscriptPsiElement> named = isFromImport() ? paths.subList(Math.min(1, paths.size()), paths.size()) : paths;
        List<TscriptImportSegment> result = new ArrayList<>();
        for (TscriptPsiElement path : named) {
            List<TscriptImportSegment> segments = path.childrenOfType(TscriptImportSegment.class);
            if (!segments.isEmpty()) result.add(segments.get(segments.size() - 1));
        }
        return result;
    }
}
