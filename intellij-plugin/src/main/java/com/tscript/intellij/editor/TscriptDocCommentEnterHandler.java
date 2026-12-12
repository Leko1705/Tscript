package com.tscript.intellij.editor;

import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegate;
import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegateAdapter;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.actionSystem.EditorActionHandler;
import com.intellij.openapi.editor.ex.EditorEx;
import com.intellij.openapi.editor.highlighter.HighlighterIterator;
import com.intellij.openapi.util.Ref;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;

/**
 * Enter in doc comments ({@code #* ... *#}):
 * <ul>
 *     <li>after an opening {@code #*} that is not closed yet, completes the comment:
 *     <pre>
 * #*
 *  * &lt;caret&gt;
 *  *#</pre></li>
 *     <li>on a {@code * } line inside a comment, the new line starts with {@code * } as well.</li>
 * </ul>
 */
public class TscriptDocCommentEnterHandler extends EnterHandlerDelegateAdapter {

    @Override
    public Result preprocessEnter(@NotNull PsiFile file, @NotNull Editor editor, @NotNull Ref<Integer> caretOffsetRef,
                                  @NotNull Ref<Integer> caretAdvance, @NotNull DataContext dataContext,
                                  EditorActionHandler originalHandler) {
        if (!(file instanceof TscriptFile) || !(editor instanceof EditorEx ex)) return Result.Continue;
        Document document = editor.getDocument();
        int offset = caretOffsetRef.get();
        if (offset <= 0 || offset > document.getTextLength()) return Result.Continue;
        CharSequence text = document.getCharsSequence();
        int line = document.getLineNumber(offset);
        int lineStart = document.getLineStartOffset(line);
        int lineEnd = document.getLineEndOffset(line);
        String before = text.subSequence(lineStart, offset).toString();
        String after = text.subSequence(offset, lineEnd).toString();

        // the comment token at the caret, from the editor's lexer (the PSI may not be committed)
        HighlighterIterator iterator = ex.getHighlighter().createIterator(offset - 1);
        if (iterator.atEnd() || iterator.getTokenType() != TscriptTokenTypes.BLOCK_COMMENT) return Result.Continue;
        int commentStart = iterator.getStart();
        int commentEnd = iterator.getEnd();

        String trimmed = before.stripTrailing();
        if (trimmed.endsWith("#*") && lineStart + trimmed.length() - 2 == commentStart && after.isBlank()) {
            if (isClosed(text.subSequence(commentStart, commentEnd).toString())) return Result.Continue;
            String indent = indentOf(before);
            String inserted = "\n" + indent + " * \n" + indent + " *#";
            document.replaceString(lineStart + trimmed.length(), lineEnd, inserted);
            editor.getCaretModel().moveToOffset(lineStart + trimmed.length() + 1 + indent.length() + 3);
            return Result.Stop;
        }

        // inside the comment, after the leading '*' of a line: continue with '* '
        if (offset <= commentStart + 2 || offset >= commentEnd) return Result.Continue;
        String content = before.stripLeading();
        if (!content.startsWith("*") || content.startsWith("*#") || before.contains("#*")) return Result.Continue;
        if (after.stripLeading().startsWith("*#")) return Result.Continue;
        String indent = indentOf(before);
        String prefix = "\n" + indent + "* ";
        document.replaceString(offset, offset + (after.length() - after.stripLeading().length()), prefix);
        editor.getCaretModel().moveToOffset(offset + prefix.length());
        return Result.Stop;
    }

    /**
     * Whether a comment token that starts with {@code #*} is closed by its own {@code *#}: an
     * unclosed one reaches until the {@code *#} of the next comment (or the end of the file).
     */
    private static boolean isClosed(String comment) {
        if (comment.length() < 4 || !comment.endsWith("*#")) return false;
        return !comment.substring(2, comment.length() - 2).contains("#*");
    }

    private static String indentOf(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        return line.substring(0, i);
    }

    @Override
    public Result postProcessEnter(@NotNull PsiFile file, @NotNull Editor editor, @NotNull DataContext dataContext) {
        return EnterHandlerDelegate.Result.Continue;
    }
}
