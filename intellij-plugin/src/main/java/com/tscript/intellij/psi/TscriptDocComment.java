package com.tscript.intellij.psi;

import com.intellij.psi.PsiDocCommentBase;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiWhiteSpace;
import com.intellij.psi.impl.source.tree.PsiCommentImpl;
import com.intellij.psi.tree.IElementType;
import com.intellij.openapi.util.text.StringUtil;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A block comment {@code #* ... *#}. Its text is markdown: the IDE renders it in place
 * ("Render Documentation", like KDoc) and in the quick documentation of the declaration below it.
 */
public class TscriptDocComment extends PsiCommentImpl implements PsiDocCommentBase {

    public TscriptDocComment(@NotNull IElementType type, @NotNull CharSequence text) {
        super(type, text);
    }

    /** The declaration directly below the comment (no blank line between them), if any. */
    @Override
    public @Nullable PsiElement getOwner() {
        PsiElement next = getNextSibling();
        while (next instanceof PsiWhiteSpace) {
            if (StringUtil.countNewLines(next.getText()) > 1) return null;
            next = next.getNextSibling();
        }
        if (next instanceof TscriptNamedElement) return next;
        if (next != null && next.getNode().getElementType() == TscriptElementTypes.VAR_DECL_STMT) {
            for (PsiElement child = next.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof TscriptVariable) return child;
            }
        }
        return null;
    }

    /** The markdown of the comment: without {@code #*}, {@code *#}, leading {@code *} and common indentation. */
    public @NotNull String getMarkdown() {
        return markdownOf(getText());
    }

    public static @NotNull String markdownOf(@NotNull String text) {
        String body = text.startsWith("#*") ? text.substring(2) : text;
        if (body.endsWith("*#")) body = body.substring(0, body.length() - 2);
        String[] lines = body.split("\n", -1);
        // ' * text' continuation lines
        boolean starred = true;
        for (int i = 1; i < lines.length; i++) {
            String trimmed = lines[i].strip();
            if (!trimmed.isEmpty() && !trimmed.startsWith("*")) starred = false;
        }
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (starred && i > 0) {
                String trimmed = line.stripLeading();
                if (trimmed.startsWith("*")) {
                    trimmed = trimmed.substring(1);
                    line = trimmed.startsWith(" ") ? trimmed.substring(1) : trimmed;
                }
                else line = trimmed;
            }
            lines[i] = line.stripTrailing();
        }
        // the first line follows '#*': it has no indentation of its own
        if (lines.length > 0) lines[0] = lines[0].strip();
        int indent = Integer.MAX_VALUE;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            int spaces = 0;
            while (spaces < lines[i].length() && lines[i].charAt(spaces) == ' ') spaces++;
            indent = Math.min(indent, spaces);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (i > 0 && indent != Integer.MAX_VALUE && line.length() >= indent) line = line.substring(indent);
            if (i > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString().strip();
    }

    @Override
    public String toString() {
        return "TscriptDocComment";
    }
}
