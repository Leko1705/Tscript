package com.tscript.intellij.editor;

import com.intellij.lang.ASTNode;
import com.intellij.lang.folding.FoldingBuilderEx;
import com.intellij.lang.folding.FoldingDescriptor;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.TscriptImportStatement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class TscriptFoldingBuilder extends FoldingBuilderEx implements DumbAware {

    private static final TokenSet BRACED = TokenSet.create(
            TscriptElementTypes.BLOCK, TscriptElementTypes.CLASS_BODY, TscriptElementTypes.NAMESPACE_BODY,
            TscriptElementTypes.ENUM_BODY, TscriptElementTypes.SWITCH_BODY, TscriptElementTypes.DICT_LITERAL);

    @Override
    public FoldingDescriptor @NotNull [] buildFoldRegions(@NotNull PsiElement root, @NotNull Document document, boolean quick) {
        List<FoldingDescriptor> descriptors = new ArrayList<>();
        collect(root.getNode(), document, descriptors);
        foldImports(root, document, descriptors);
        return descriptors.toArray(FoldingDescriptor.EMPTY_ARRAY);
    }

    private void collect(ASTNode node, Document document, List<FoldingDescriptor> descriptors) {
        IElementType type = node.getElementType();
        TextRange range = node.getTextRange();
        if (range.getLength() > 1 && spansLines(range, document)) {
            if (BRACED.contains(type) || type == TscriptElementTypes.ARRAY_LITERAL) {
                descriptors.add(new FoldingDescriptor(node, range));
            }
            else if (type == TscriptTokenTypes.BLOCK_COMMENT) {
                descriptors.add(new FoldingDescriptor(node, range));
            }
        }
        for (ASTNode child = node.getFirstChildNode(); child != null; child = child.getTreeNext()) {
            collect(child, document, descriptors);
        }
    }

    private void foldImports(PsiElement root, Document document, List<FoldingDescriptor> descriptors) {
        List<TscriptImportStatement> imports = new ArrayList<>(PsiTreeUtil.getChildrenOfTypeAsList(root, TscriptImportStatement.class));
        if (imports.size() < 2) return;
        TscriptImportStatement first = imports.get(0);
        TscriptImportStatement last = imports.get(imports.size() - 1);
        int start = first.getTextRange().getStartOffset();
        // fold behind the first 'import' keyword so the region stays recognizable
        PsiElement keyword = first.getFirstChild();
        if (keyword != null) start = keyword.getTextRange().getEndOffset() + 1;
        TextRange range = new TextRange(Math.min(start, last.getTextRange().getEndOffset()), last.getTextRange().getEndOffset());
        if (range.getLength() > 0 && spansLines(range, document)) {
            descriptors.add(new FoldingDescriptor(first.getNode(), range, null, "..."));
        }
    }

    private static boolean spansLines(TextRange range, Document document) {
        return document.getLineNumber(range.getStartOffset()) < document.getLineNumber(range.getEndOffset());
    }

    @Override
    public @Nullable String getPlaceholderText(@NotNull ASTNode node) {
        IElementType type = node.getElementType();
        if (type == TscriptTokenTypes.BLOCK_COMMENT) return "#*...*#";
        if (type == TscriptElementTypes.ARRAY_LITERAL) return "[...]";
        if (type == TscriptElementTypes.IMPORT_STMT || type == TscriptElementTypes.FROM_IMPORT_STMT) return "...";
        return "{...}";
    }

    @Override
    public boolean isCollapsedByDefault(@NotNull ASTNode node) {
        IElementType type = node.getElementType();
        return type == TscriptElementTypes.IMPORT_STMT || type == TscriptElementTypes.FROM_IMPORT_STMT;
    }
}
