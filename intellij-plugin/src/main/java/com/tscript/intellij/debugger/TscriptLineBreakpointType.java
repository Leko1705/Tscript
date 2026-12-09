package com.tscript.intellij.debugger;

import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.xdebugger.breakpoints.XBreakpointProperties;
import com.intellij.xdebugger.breakpoints.XLineBreakpointType;
import com.tscript.intellij.lang.TscriptFileType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Line breakpoints in Tscript files. Their conditions are evaluated by the Tscript runtime. */
@SuppressWarnings("rawtypes")
public class TscriptLineBreakpointType extends XLineBreakpointType<XBreakpointProperties> {

    public static final String ID = "tscript-line";

    public TscriptLineBreakpointType() {
        super(ID, "Tscript Line Breakpoints");
    }

    @Override
    public boolean canPutAt(@NotNull VirtualFile file, int line, @NotNull Project project) {
        if (!file.getFileType().equals(TscriptFileType.INSTANCE)) return false;
        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null || line < 0 || line >= document.getLineCount()) return false;
        String text = document.getText(new com.intellij.openapi.util.TextRange(
                document.getLineStartOffset(line), document.getLineEndOffset(line))).strip();
        // lines with code; '}' alone does not execute anything
        return !text.isEmpty() && !text.startsWith("#") && !text.equals("}") && !text.equals("{");
    }

    @Override
    public @Nullable XBreakpointProperties createBreakpointProperties(@NotNull VirtualFile file, int line) {
        return null;
    }
}
