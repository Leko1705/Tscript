package com.tscript.intellij.docs;

import com.intellij.lang.documentation.AbstractDocumentationProvider;
import com.intellij.lang.documentation.DocumentationMarkup;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.markdown.utils.doc.DocMarkdownToHtmlConverter;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiDocCommentBase;
import com.intellij.psi.SyntaxTraverser;
import com.tscript.intellij.lang.TscriptLanguage;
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
import java.util.function.Consumer;

public class TscriptDocumentationProvider extends AbstractDocumentationProvider {

    @Override
    public @Nullable String getQuickNavigateInfo(PsiElement element, PsiElement originalElement) {
        if (element instanceof TscriptFile file) return moduleDefinition(file);
        if (!(element instanceof TscriptNamedElement named)) return null;
        String loc = location(named);
        return TscriptSignature.of(named, inferredResult(named)).html(element.getProject())
                + (loc.isEmpty() ? "" : "<br>" + StringUtil.escapeXmlEntities(loc.trim()));
    }

    /**
     * The type the IDE infers for declarations without hint: the result type of functions, the
     * type of variables and fields (null if there is none).
     */
    static @Nullable String inferredResult(@NotNull PsiElement element) {
        return com.tscript.intellij.types.TscriptTypeInference.inferredTypeText(element);
    }

    /** {@code module json} and the path of its file, or null for a file that is no module. */
    private static @Nullable String moduleDefinition(@NotNull TscriptFile file) {
        String name = file.getModuleName();
        if (name == null) return null;
        boolean isPackage = TscriptFile.INIT_FILE_NAME.equals(file.getName());
        StringBuilder sb = new StringBuilder();
        sb.append("<b>").append(isPackage ? "package" : "module").append("</b> ").append(StringUtil.escapeXmlEntities(name));
        com.intellij.openapi.vfs.VirtualFile virtualFile = file.getOriginalFile().getVirtualFile();
        if (virtualFile != null) {
            sb.append("<br><small>").append(StringUtil.escapeXmlEntities(
                    com.intellij.openapi.util.io.FileUtil.getLocationRelativeToUserHome(virtualFile.getPresentableUrl()))).append("</small>");
        }
        return sb.toString();
    }

    /** The documentation of a module: the block comment at the top of its file. */
    private static @Nullable String moduleDoc(@NotNull TscriptFile file) {
        String definition = moduleDefinition(file);
        if (definition == null) return null;
        StringBuilder sb = new StringBuilder();
        sb.append(DocumentationMarkup.DEFINITION_START).append(definition).append(DocumentationMarkup.DEFINITION_END);
        TscriptDocComment comment = file.getModuleDocComment();
        String rendered = comment == null ? "" : renderMarkdown(comment);
        if (!rendered.isBlank()) {
            sb.append(DocumentationMarkup.CONTENT_START).append(rendered).append(DocumentationMarkup.CONTENT_END);
        }
        return sb.toString();
    }

    @Override
    public @Nullable String generateDoc(PsiElement element, @Nullable PsiElement originalElement) {
        if (element instanceof TscriptFile file) return moduleDoc(file);
        if (!(element instanceof TscriptNamedElement named)) return null;
        StringBuilder sb = new StringBuilder();
        sb.append(DocumentationMarkup.DEFINITION_START);
        String loc = location(named);
        if (!loc.isEmpty()) sb.append("<small>").append(StringUtil.escapeXmlEntities(loc.trim())).append("</small><br>");
        sb.append(TscriptSignature.of(named, inferredResult(named)).html(element.getProject()));
        sb.append(DocumentationMarkup.DEFINITION_END);

        String comment = findComment(named);
        if (comment != null && !comment.isBlank()) {
            sb.append(DocumentationMarkup.CONTENT_START);
            sb.append(comment);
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
        else if (file instanceof TscriptFile tscriptFile && tscriptFile.getModuleName() != null) {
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
        return TscriptSignature.of(element, null).text();
    }

    private static @NotNull String oldSignature(@NotNull TscriptNamedElement element) {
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

    /**
     * The comment directly above a declaration as HTML: a block comment rendered as markdown,
     * or consecutive '#' lines (one line each).
     */
    public static @Nullable String findComment(@NotNull PsiElement element) {
        PsiElement anchor = element instanceof TscriptVariable && element.getParent() instanceof TscriptPsiElement
                && !(element.getParent() instanceof TscriptFile) ? element.getParent() : element;
        List<String> lines = new ArrayList<>();
        PsiElement prev = anchor.getPrevSibling();
        while (prev != null) {
            if (prev instanceof PsiWhiteSpace) {
                if (StringUtil.countNewLines(prev.getText()) > 1) break;
            }
            else if (prev instanceof TscriptDocComment comment) {
                if (lines.isEmpty()) return renderMarkdown(comment);
                break;
            }
            else if (prev instanceof PsiComment comment) {
                // '# text': one space after '#' is no part of the text (code examples are indented further)
                String text = comment.getText().substring(1).stripTrailing();
                lines.add(text.startsWith(" ") ? text.substring(1) : text);
            }
            else break;
            prev = prev.getPrevSibling();
        }
        if (lines.isEmpty()) return null;
        Collections.reverse(lines);
        return renderLineComment(element.getProject(), lines);
    }

    /**
     * '#' comment lines as HTML: lines indented by four spaces are Tscript code examples
     * (highlighted code blocks), empty lines separate paragraphs.
     */
    static @NotNull String renderLineComment(@NotNull com.intellij.openapi.project.Project project, @NotNull List<String> lines) {
        StringBuilder sb = new StringBuilder();
        StringBuilder code = new StringBuilder();
        StringBuilder paragraph = new StringBuilder();
        Runnable flushParagraph = () -> {
            if (paragraph.isEmpty()) return;
            sb.append("<p>").append(paragraph.toString().trim()).append("</p>");
            paragraph.setLength(0);
        };
        Runnable flushCode = () -> {
            if (code.isEmpty()) return;
            com.intellij.lang.documentation.QuickDocHighlightingHelper.appendStyledCodeBlock(sb, project, TscriptLanguage.INSTANCE, code.toString().stripTrailing());
            code.setLength(0);
        };
        for (String line : lines) {
            if (line.startsWith("    ") && !line.isBlank()) {
                flushParagraph.run();
                code.append(line.substring(4)).append('\n');
            }
            else if (line.isBlank()) {
                flushParagraph.run();
                if (!code.isEmpty()) code.append('\n');
            }
            else {
                flushCode.run();
                if (!paragraph.isEmpty()) paragraph.append(line.startsWith("- ") ? "<br>" : " ");
                paragraph.append(StringUtil.escapeXmlEntities(line.trim()));
            }
        }
        flushParagraph.run();
        flushCode.run();
        return sb.toString();
    }

    /** The markdown of a block comment as HTML (code blocks are highlighted as Tscript). */
    public static @NotNull String renderMarkdown(@NotNull TscriptDocComment comment) {
        String markdown = comment.getMarkdown();
        if (markdown.isBlank()) return "";
        return DocMarkdownToHtmlConverter.convert(comment.getProject(), markdown, TscriptLanguage.INSTANCE);
    }

    // ------------------------------------------------------------------ rendered doc comments

    @Override
    public void collectDocComments(@NotNull PsiFile file, @NotNull Consumer<? super @NotNull PsiDocCommentBase> sink) {
        if (!(file instanceof TscriptFile)) return;
        for (TscriptDocComment comment : SyntaxTraverser.psiTraverser(file).filter(TscriptDocComment.class)) {
            sink.accept(comment);
        }
    }

    @Override
    public @Nullable PsiDocCommentBase findDocComment(@NotNull PsiFile file, @NotNull TextRange range) {
        PsiElement element = file.findElementAt(range.getStartOffset());
        return element instanceof TscriptDocComment comment && comment.getTextRange().equals(range) ? comment : null;
    }

    @Override
    public @Nullable String generateRenderedDoc(@NotNull PsiDocCommentBase comment) {
        return comment instanceof TscriptDocComment doc ? renderMarkdown(doc) : null;
    }
}
