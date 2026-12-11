package com.tscript.intellij.docs;

import com.intellij.lang.documentation.QuickDocHighlightingHelper;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.annotator.TscriptAnnotator;
import com.tscript.intellij.highlighting.TscriptColors;
import com.tscript.intellij.lang.TscriptLanguage;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The signature of a declaration ({@code public static function foo(a: Integer, b = 1): String}) as
 * text and as HTML highlighted like the editor: keywords and literals by the lexer, the names
 * with the semantic colors of the annotator.
 */
final class TscriptSignature {

    /** A part of a signature; parts without key are highlighted by the lexer. */
    private record Part(String text, @Nullable TextAttributesKey key) {
    }

    private final List<Part> parts = new ArrayList<>();

    private TscriptSignature code(String text) {
        parts.add(new Part(text, null));
        return this;
    }

    private TscriptSignature named(@Nullable String text, @Nullable TextAttributesKey key) {
        if (text != null) parts.add(new Part(text, key == null ? TscriptColors.IDENTIFIER : key));
        return this;
    }

    /** @param inferredResult the inferred result type of a function or type of a variable without hint (or null) */
    static @NotNull TscriptSignature of(@NotNull TscriptNamedElement element, @Nullable String inferredResult) {
        TscriptSignature s = new TscriptSignature();
        TscriptVisibility visibility = TscriptMember.getContainingType(element) instanceof TscriptClassDeclaration
                ? TscriptMember.getVisibility(element) : null;
        if (visibility != null) s.code(visibility.keyword() + " ");
        if (element instanceof TscriptFunctionDeclaration function) {
            StringBuilder modifiers = new StringBuilder();
            if (function.isMethod() && function.isStatic()) modifiers.append("static ");
            if (function.isOverridden()) modifiers.append("overridden ");
            if (function.isAbstract()) modifiers.append("abstract ");
            if (function.isNative()) modifiers.append("native ");
            if (function.isOperator()) modifiers.append("operator ");
            s.code(modifiers + "function ").named(function.getName(), TscriptAnnotator.declarationColorOf(function));
            if (function.getParameterList() != null) s.parameters(function.getParameters());
            s.result(function.getReturnTypeHint(), inferredResult);
        }
        else if (element instanceof TscriptClassDeclaration cls) {
            s.code((cls.isNative() ? "native " : "") + (cls.isAbstract() ? "abstract " : "") + "class ")
                    .named(cls.getName(), TscriptAnnotator.declarationColorOf(cls));
            TscriptReferenceExpression superRef = cls.getSuperClassReference();
            if (superRef != null) s.code(" : ").named(superRef.getText(), TscriptColors.CLASS_NAME);
        }
        else if (element instanceof TscriptVariable variable) {
            if (variable.isStatic()) s.code("static ");
            s.code(variable.isConstant() ? "const " : "var ").named(variable.getName(), TscriptAnnotator.declarationColorOf(variable));
            s.result(variable.getTypeHint(), inferredResult);
            PsiElement initializer = variable.getInitializer();
            if (initializer != null) s.code(" = " + StringUtil.shortenTextWithEllipsis(initializer.getText(), 60, 0));
        }
        else if (element instanceof TscriptParameter parameter) {
            s.code(parameter.isClosure() ? "closure " : "parameter ").parameter(parameter);
        }
        else if (element instanceof TscriptEnumConstant constant) {
            TscriptTypeDeclaration owner = TscriptMember.getContainingType(constant);
            if (owner != null) s.named(owner.getName(), TscriptColors.CLASS_NAME).code(".");
            s.named(constant.getName(), TscriptColors.ENUM_CONSTANT);
        }
        else if (element instanceof TscriptLambdaExpression lambda) {
            s.code("function").parameters(lambda.getParameters()).result(lambda.getReturnTypeHint(), inferredResult);
        }
        else {
            s.code(element.getKindName() + " ").named(element.getName(), TscriptAnnotator.declarationColorOf(element));
        }
        return s;
    }

    private TscriptSignature parameters(List<TscriptParameter> parameters) {
        code("(");
        for (int i = 0; i < parameters.size(); i++) {
            if (i > 0) code(", ");
            parameter(parameters.get(i));
        }
        return code(")");
    }

    private TscriptSignature parameter(TscriptParameter parameter) {
        if (parameter.isConstant()) code("const ");
        named(parameter.getName(), TscriptColors.PARAMETER);
        TscriptTypeHint hint = parameter.getTypeHint();
        if (hint != null) code(": " + hint.getPresentableText());
        PsiElement defaultValue = parameter.getDefaultValue();
        if (defaultValue != null) code(" = " + defaultValue.getText());
        return this;
    }

    /** The result type (or variable type): the hint, or the type inferred by the IDE (if known). */
    private TscriptSignature result(@Nullable TscriptTypeHint hint, @Nullable String inferred) {
        if (hint != null) return code(": " + hint.getPresentableText());
        if (inferred != null) return code(": " + inferred);
        return this;
    }

    String text() {
        StringBuilder sb = new StringBuilder();
        for (Part part : parts) sb.append(part.text());
        return sb.toString();
    }

    String html(@NotNull Project project) {
        StringBuilder sb = new StringBuilder();
        for (Part part : parts) {
            if (part.key() == null) QuickDocHighlightingHelper.appendStyledSignatureFragment(sb, project, TscriptLanguage.INSTANCE, part.text());
            else QuickDocHighlightingHelper.appendStyledSignatureFragment(sb, StringUtil.escapeXmlEntities(part.text()), part.key());
        }
        return sb.toString();
    }
}
