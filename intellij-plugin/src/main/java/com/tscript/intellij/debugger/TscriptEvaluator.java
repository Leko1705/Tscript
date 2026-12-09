package com.tscript.intellij.debugger;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.EvaluationException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Evaluates expressions in the scope of a stopped frame. */
public class TscriptEvaluator extends XDebuggerEvaluator {

    private final DebugSession session;
    private final long threadId;
    private final int frameIndex;

    public TscriptEvaluator(@NotNull DebugSession session, long threadId, int frameIndex) {
        this.session = session;
        this.threadId = threadId;
        this.frameIndex = frameIndex;
    }

    @Override
    public void evaluate(@NotNull String expression, @NotNull XEvaluationCallback callback, @Nullable XSourcePosition position) {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                DebugSession.Value value = session.evaluate(threadId, frameIndex, stripSemicolon(expression));
                callback.evaluated(new TscriptValue(session, new DebugSession.Variable(expression.trim(),
                        DebugSession.Variable.Kind.LOCAL, value), TscriptValue.Owner.none()));
            }
            catch (EvaluationException e) {
                callback.errorOccurred(e.getMessage());
            }
            catch (RuntimeException e) {
                callback.errorOccurred(e.getMessage() == null ? e.toString() : e.getMessage());
            }
        });
    }

    static String stripSemicolon(String expression) {
        String text = expression.strip();
        while (text.endsWith(";")) text = text.substring(0, text.length() - 1).strip();
        return text;
    }

    /** The expression under the mouse for 'Quick Evaluate' and value hints: a name or a member access. */
    @Override
    public @Nullable TextRange getExpressionRangeAtOffset(Project project, Document document, int offset, boolean sideEffectsAllowed) {
        return ApplicationManager.getApplication().runReadAction((com.intellij.openapi.util.Computable<TextRange>) () -> {
            PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(document);
            if (file == null) return null;
            PsiElement leaf = file.findElementAt(offset);
            if (leaf == null || !isIdentifierLike(leaf)) return null;
            int start = leaf.getTextRange().getStartOffset();
            int end = leaf.getTextRange().getEndOffset();
            // extend to the left over 'a.b.' chains
            CharSequence text = document.getCharsSequence();
            int i = start;
            while (i > 1 && text.charAt(i - 1) == '.' && Character.isJavaIdentifierPart(text.charAt(i - 2))) {
                int j = i - 2;
                while (j > 0 && Character.isJavaIdentifierPart(text.charAt(j - 1))) j--;
                i = j;
            }
            return new TextRange(i, end);
        });
    }

    private static boolean isIdentifierLike(PsiElement leaf) {
        String text = leaf.getText();
        if (text.isEmpty() || !Character.isJavaIdentifierStart(text.charAt(0))) return false;
        for (int i = 1; i < text.length(); i++) if (!Character.isJavaIdentifierPart(text.charAt(i))) return false;
        return !KEYWORDS.contains(text) || text.equals("this");
    }

    private static final java.util.Set<String> KEYWORDS = java.util.Set.of(
            "var", "const", "function", "class", "namespace", "if", "then", "else", "while", "do", "for", "in",
            "break", "continue", "return", "try", "catch", "throw", "import", "from", "public", "protected",
            "private", "static", "abstract", "overridden", "native", "constructor", "true", "false", "null",
            "and", "or", "not", "xor", "typeof", "super", "module", "use");
}
