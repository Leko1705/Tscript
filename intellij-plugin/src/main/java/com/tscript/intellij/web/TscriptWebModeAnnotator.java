package com.tscript.intellij.web;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.highlighting.TscriptColors;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * In web-tscript mode ({@link TscriptWebModeSettings}): marks the language features of this
 * implementation the reference implementation (web-tscript) does not support, and the
 * dictionary keys that web-tscript reads differently ({@code {a: 1}} has the key "a" there).
 */
public class TscriptWebModeAnnotator implements Annotator {

    private static final Map<IElementType, String> KEYWORDS = Map.ofEntries(
            Map.entry(TscriptTokenTypes.NATIVE, "native declarations"),
            Map.entry(TscriptTokenTypes.ENUM, "enums"),
            Map.entry(TscriptTokenTypes.SWITCH, "switch statements"),
            Map.entry(TscriptTokenTypes.CONST, "constants"),
            Map.entry(TscriptTokenTypes.ABSTRACT, "abstract classes and methods"),
            Map.entry(TscriptTokenTypes.OVERRIDDEN, "'overridden'"),
            Map.entry(TscriptTokenTypes.TYPEOF, "'typeof'"),
            Map.entry(TscriptTokenTypes.OPERATOR, "operator functions"),
            Map.entry(TscriptTokenTypes.SHIFT_AL, "shift operators"),
            Map.entry(TscriptTokenTypes.SHIFT_AR, "shift operators"),
            Map.entry(TscriptTokenTypes.SHIFT_LR, "shift operators"),
            Map.entry(TscriptTokenTypes.SHIFT_AL_ASSIGN, "shift operators"),
            Map.entry(TscriptTokenTypes.SHIFT_AR_ASSIGN, "shift operators"),
            Map.entry(TscriptTokenTypes.SHIFT_LR_ASSIGN, "shift operators"));

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        PsiFile file = element.getContainingFile();
        if (file == null || TscriptBuiltins.isBuiltinsFile(file) || !TscriptWebModeSettings.isEnabled(element.getProject())) return;
        IElementType type = element.getNode().getElementType();

        String keyword = KEYWORDS.get(type);
        if (keyword != null) {
            unsupported(holder, element, keyword);
            return;
        }
        if (type == TscriptTokenTypes.INTEGER) {
            String text = element.getText().toLowerCase();
            if (text.startsWith("0x") || text.startsWith("0b") || text.startsWith("0o")) unsupported(holder, element, "binary, octal and hexadecimal literals");
            else if (text.contains("_")) unsupported(holder, element, "'_' in numbers");
            return;
        }
        if (type == TscriptTokenTypes.FLOAT) {
            String text = element.getText();
            if (text.contains("_")) unsupported(holder, element, "'_' in numbers");
            else if (text.endsWith(".") || text.contains(".e") || text.contains(".E")) unsupported(holder, element, "numbers ending with '.'");
            return;
        }
        if (element instanceof TscriptModuleDeclaration) {
            unsupported(holder, element.getFirstChild(), "module declarations");
        }
        else if (element instanceof TscriptImportStatement) {
            unsupported(holder, element, "imports");
        }
        else if (element instanceof TscriptTypeHint) {
            unsupported(holder, element, "type hints");
        }
        else if (element instanceof TscriptFunctionDeclaration function && "__main__".equals(function.getName())
                && function.getParent() instanceof PsiFile && function.getNameIdentifier() != null) {
            unsupported(holder, function.getNameIdentifier(), "__main__ functions");
        }
        else if (type == TscriptElementTypes.DICT_ENTRY) {
            annotateKey(element, holder);
        }
    }

    private static void annotateKey(PsiElement entry, AnnotationHolder holder) {
        PsiElement key = entry.getFirstChild();
        while (key != null && !TscriptElementTypes.EXPRESSIONS.contains(key.getNode().getElementType())) key = key.getNextSibling();
        if (key == null) return;
        if (key instanceof TscriptReferenceExpression ref && ref.getQualifier() == null) {
            // web-tscript reads an identifier as the string key, this implementation as a variable
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION).range(key).textAttributes(TscriptColors.WEB_DICTIONARY_KEY).create();
            if (TscriptWebModeSettings.getInstance(entry.getProject()).isWarnUnquotedKeys()) {
                holder.newAnnotation(HighlightSeverity.WARNING, "In web-tscript '" + key.getText() + "' is the string key \""
                        + key.getText() + "\", here it is the value of the variable '" + key.getText() + "'; write \""
                        + key.getText() + "\" if the string is meant").range(key).create();
            }
            return;
        }
        boolean isString = key.getNode().getElementType() == TscriptElementTypes.LITERAL_EXPR
                && key.getFirstChild().getNode().getElementType() == TscriptTokenTypes.STRING;
        if (!isString) unsupported(holder, key, "dictionary keys other than strings");
    }

    private static void unsupported(AnnotationHolder holder, PsiElement element, String feature) {
        if (element == null) return;
        holder.newAnnotation(HighlightSeverity.WARNING, "web-tscript does not support " + feature).range(element).create();
    }
}
