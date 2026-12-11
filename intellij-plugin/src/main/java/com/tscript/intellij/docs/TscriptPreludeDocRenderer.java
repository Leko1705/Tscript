package com.tscript.intellij.docs;

import com.intellij.codeInsight.documentation.render.DocRenderManager;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.event.EditorFactoryEvent;
import com.intellij.openapi.editor.event.EditorFactoryListener;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;

/**
 * Editors of the prelude show its documentation comments rendered (like "Render All Doc
 * Comments" in Reader Mode), whatever the global setting is. The user can still switch
 * the rendering off for the editor.
 */
public final class TscriptPreludeDocRenderer implements EditorFactoryListener {

    @Override
    public void editorCreated(@NotNull EditorFactoryEvent event) {
        Editor editor = event.getEditor();
        if (editor.getEditorKind() == EditorKind.DIFF) return;
        if (!TscriptBuiltins.isBuiltinsFile(FileDocumentManager.getInstance().getFile(editor.getDocument()))) return;
        DocRenderManager.setDocRenderingEnabled(editor, true);
    }
}
