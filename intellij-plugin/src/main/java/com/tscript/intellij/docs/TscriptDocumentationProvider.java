package com.tscript.intellij.docs;

import com.intellij.lang.documentation.AbstractDocumentationProvider;
import com.intellij.lang.documentation.DocumentationMarkup;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiWhiteSpace;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.intellij.resolve.TscriptCallUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TscriptDocumentationProvider extends AbstractDocumentationProvider {

    @Override
    public @Nullable String getQuickNavigateInfo(PsiElement element, PsiElement originalElement) {
        if (!(element instanceof TscriptNamedElement named)) return null;
        return StringUtil.escapeXmlEntities(signature(named)) + location(named);
    }

    @Override
    public @Nullable String generateDoc(PsiElement element, @Nullable PsiElement originalElement) {
        if (!(element instanceof TscriptNamedElement named)) return null;
        StringBuilder sb = new StringBuilder();
        sb.append(DocumentationMarkup.DEFINITION_START);
        String loc = location(named);
        if (!loc.isEmpty()) sb.append("<small>").append(loc.trim()).append("</small><br>");
        sb.append(StringUtil.escapeXmlEntities(signature(named)));
        sb.append(DocumentationMarkup.DEFINITION_END);

        String comment = findComment(named);
        if (comment != null && !comment.isBlank()) {
            sb.append(DocumentationMarkup.CONTENT_START);
            sb.append(StringUtil.escapeXmlEntities(comment).replace("\n", "<br>"));
            sb.append(DocumentationMarkup.CONTENT_END);
        }

        List<TscriptParameter> parameters = named instanceof TscriptClassDeclaration cls ? TscriptCallUtil.getParameters(cls)
                : named instanceof TscriptParametersOwner owner ? owner.getParameters() : List.of();
        if (!parameters.isEmpty()) {
            sb.append(DocumentationMarkup.SECTIONS_START);
            sb.append(DocumentationMarkup.SECTION_HEADER_START).append("Parameters:").append(DocumentationMarkup.SECTION_SEPARATOR);
            for (TscriptParameter parameter : parameters) {
                sb.append("<code>").append(StringUtil.escapeXmlEntities(TscriptPsiUtil.parameterText(parameter))).append("</code><br>");
            }
            sb.append(DocumentationMarkup.SECTION_END);
            sb.append(DocumentationMarkup.SECTIONS_END);
        }
        return sb.toString();
    }

    private static String location(TscriptNamedElement element) {
        PsiFile file = element.getContainingFile();
        TscriptTypeDeclaration owner = TscriptMember.getContainingType(element);
        StringBuilder sb = new StringBuilder();
        if (TscriptBuiltins.isBuiltinsFile(file)) sb.append("builtin");
        else if (file instanceof TscriptFile tscriptFile && tscriptFile.getModuleName() != null
                && !(element instanceof TscriptModuleDeclaration)) {
            sb.append("module ").append(tscriptFile.getModuleName());
        }
        if (owner != null && owner.getName() != null) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(owner.getKindName()).append(' ').append(owner.getName());
        }
        return sb.isEmpty() ? "" : "\n[" + sb + "]";
    }

    /** A declaration like {@code public static function foo(a, b = 1)}. */
    public static @NotNull String signature(@NotNull TscriptNamedElement element) {
        StringBuilder sb = new StringBuilder();
        TscriptVisibility visibility = TscriptMember.getContainingType(element) instanceof TscriptClassDeclaration
                ? TscriptMember.getVisibility(element) : null;
        if (visibility != null) sb.append(visibility.keyword()).append(' ');
        if (element instanceof TscriptFunctionDeclaration function) {
            if (function.isMethod() && function.isStatic()) sb.append("static ");
            if (function.isOverridden()) sb.append("overridden ");
            if (function.isAbstract()) sb.append("abstract ");
            if (function.isNative()) sb.append("native ");
            sb.append("function ").append(TscriptPsiUtil.getPresentableText(function));
        }
        else if (element instanceof TscriptClassDeclaration cls) {
            if (cls.isAbstract()) sb.append("abstract ");
            sb.append("class ").append(cls.getName());
            TscriptReferenceExpression superRef = cls.getSuperClassReference();
            if (superRef != null) sb.append(" : ").append(superRef.getText());
        }
        else if (element instanceof TscriptVariable variable) {
            if (variable.isStatic()) sb.append("static ");
            sb.append(variable.isConstant() ? "const " : "var ").append(variable.getName());
            PsiElement initializer = variable.getInitializer();
            if (initializer != null) sb.append(" = ").append(StringUtil.shortenTextWithEllipsis(initializer.getText(), 60, 0));
        }
        else if (element instanceof TscriptParameter parameter) {
            sb.append(parameter.isClosure() ? "closure " : "parameter ").append(TscriptPsiUtil.parameterText(parameter));
        }
        else if (element instanceof TscriptEnumConstant constant) {
            TscriptTypeDeclaration owner = TscriptMember.getContainingType(constant);
            sb.append(owner == null ? "" : owner.getName() + ".").append(constant.getName());
        }
        else {
            sb.append(element.getKindName()).append(' ').append(element.getName());
        }
        return sb.toString();
    }

    /** The comment directly above a declaration (consecutive '#' lines or one block comment). */
    public static @Nullable String findComment(@NotNull PsiElement element) {
        PsiElement anchor = element instanceof TscriptVariable && element.getParent() instanceof TscriptPsiElement
                && !(element.getParent() instanceof TscriptFile) ? element.getParent() : element;
        List<String> lines = new ArrayList<>();
        PsiElement prev = anchor.getPrevSibling();
        while (prev != null) {
            if (prev instanceof PsiWhiteSpace) {
                if (StringUtil.countNewLines(prev.getText()) > 1) break;
            }
            else if (prev instanceof PsiComment comment) {
                if (comment.getNode().getElementType() == TscriptTokenTypes.BLOCK_COMMENT) {
                    if (lines.isEmpty()) lines.add(cleanBlockComment(comment.getText()));
                    break;
                }
                lines.add(comment.getText().substring(1).trim());
            }
            else break;
            prev = prev.getPrevSibling();
        }
        if (lines.isEmpty()) return null;
        Collections.reverse(lines);
        return String.join("\n", lines);
    }

    private static String cleanBlockComment(String text) {
        String body = text.startsWith("#*") ? text.substring(2) : text;
        if (body.endsWith("*#")) body = body.substring(0, body.length() - 2);
        StringBuilder sb = new StringBuilder();
        for (String line : body.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("*")) trimmed = trimmed.substring(1).trim();
            if (!trimmed.isEmpty()) {
                if (!sb.isEmpty()) sb.append('\n');
                sb.append(trimmed);
            }
        }
        return sb.toString();
    }
}
