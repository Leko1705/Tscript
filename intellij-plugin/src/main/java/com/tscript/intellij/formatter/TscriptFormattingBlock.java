package com.tscript.intellij.formatter;

import com.intellij.formatting.*;
import com.intellij.lang.ASTNode;
import com.intellij.psi.TokenType;
import com.intellij.psi.formatter.common.AbstractBlock;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.tscript.intellij.lexer.TscriptTokenTypes.*;
import static com.tscript.intellij.parser.TscriptElementTypes.*;

public class TscriptFormattingBlock extends AbstractBlock {

    /** Containers whose content is indented between their braces/brackets. */
    private static final TokenSet INDENTED_CONTAINERS = TokenSet.create(
            BLOCK, CLASS_BODY, NAMESPACE_BODY, ENUM_BODY, SWITCH_BODY, DICT_LITERAL, ARRAY_LITERAL);
    private static final TokenSet LIST_CONTAINERS = TokenSet.create(ARGUMENT_LIST, PARAMETER_LIST, CLOSURE_LIST);
    private static final TokenSet OPENING_AND_CLOSING = TokenSet.create(LBRACE, RBRACE, LBRACKET, RBRACKET, LPAREN, RPAREN);
    /** Statements with a sub statement as body. */
    private static final TokenSet STATEMENTS_WITH_BODY = TokenSet.create(
            IF_STMT, WHILE_STMT, FOR_STMT, DO_WHILE_STMT, CASE_CLAUSE, DEFAULT_CLAUSE, TRY_STMT);
    private static final TokenSet CONTINUATION_PARENTS = TokenSet.create(
            BINARY_EXPR, ASSIGN_EXPR, VAR_DECL_STMT, RANGE_EXPR, DICT_ENTRY);

    private final Indent indent;
    private final TscriptFormattingModelBuilder.Spacings spacing;

    public TscriptFormattingBlock(@NotNull ASTNode node, @Nullable Wrap wrap, @Nullable Alignment alignment,
                                  @NotNull Indent indent, @NotNull TscriptFormattingModelBuilder.Spacings spacing) {
        super(node, wrap, alignment);
        this.indent = indent;
        this.spacing = spacing;
    }

    @Override
    protected List<Block> buildChildren() {
        List<Block> blocks = new ArrayList<>();
        for (ASTNode child = myNode.getFirstChildNode(); child != null; child = child.getTreeNext()) {
            if (child.getElementType() == TokenType.WHITE_SPACE || child.getTextLength() == 0) continue;
            blocks.add(new TscriptFormattingBlock(child, null, null, childIndent(child), spacing));
        }
        return blocks;
    }

    private Indent childIndent(ASTNode child) {
        IElementType parentType = myNode.getElementType();
        IElementType type = child.getElementType();

        if (INDENTED_CONTAINERS.contains(parentType)) {
            return OPENING_AND_CLOSING.contains(type) ? Indent.getNoneIndent() : Indent.getNormalIndent();
        }
        if (LIST_CONTAINERS.contains(parentType)) {
            return OPENING_AND_CLOSING.contains(type) ? Indent.getNoneIndent() : Indent.getContinuationWithoutFirstIndent();
        }
        if (STATEMENTS_WITH_BODY.contains(parentType) && isBodyStatement(child)) {
            return Indent.getNormalIndent();
        }
        if (CONTINUATION_PARENTS.contains(parentType) && child != myNode.getFirstChildNode()) {
            return Indent.getContinuationIndent();
        }
        return Indent.getNoneIndent();
    }

    /** True for a sub statement (not a block, not an 'else if') that is the body of an if/while/... */
    private boolean isBodyStatement(ASTNode child) {
        IElementType type = child.getElementType();
        if (!STATEMENTS.contains(type) || type == BLOCK) return false;
        if (type == IF_STMT && myNode.getElementType() == IF_STMT) {
            ASTNode prev = child.getTreePrev();
            while (prev != null && (prev.getElementType() == TokenType.WHITE_SPACE || COMMENTS.contains(prev.getElementType()))) {
                prev = prev.getTreePrev();
            }
            if (prev != null && prev.getElementType() == ELSE) return false;
        }
        return true;
    }

    @Override
    public Indent getIndent() {
        return indent;
    }

    @Override
    public @Nullable Spacing getSpacing(@Nullable Block child1, @NotNull Block child2) {
        return spacing.getSpacing(this, child1, child2);
    }

    @Override
    public @NotNull ChildAttributes getChildAttributes(int newChildIndex) {
        IElementType type = myNode.getElementType();
        if (INDENTED_CONTAINERS.contains(type)) return new ChildAttributes(Indent.getNormalIndent(), null);
        if (LIST_CONTAINERS.contains(type)) return new ChildAttributes(Indent.getContinuationWithoutFirstIndent(), null);
        if (STATEMENTS_WITH_BODY.contains(type)) {
            // Enter after 'if x then' or 'while x do' indents the body
            List<Block> blocks = getSubBlocks();
            if (newChildIndex > 0 && newChildIndex <= blocks.size()) {
                Block previous = blocks.get(newChildIndex - 1);
                if (previous instanceof TscriptFormattingBlock block) {
                    IElementType prevType = block.getNode().getElementType();
                    if (prevType == THEN || prevType == DO || prevType == ELSE || prevType == TRY || prevType == DEFAULT) {
                        return new ChildAttributes(Indent.getNormalIndent(), null);
                    }
                }
            }
        }
        return new ChildAttributes(Indent.getNoneIndent(), null);
    }

    @Override
    public boolean isIncomplete() {
        IElementType type = myNode.getElementType();
        if (STATEMENTS_WITH_BODY.contains(type)) {
            ASTNode last = myNode.getLastChildNode();
            while (last != null && (last.getElementType() == TokenType.WHITE_SPACE || COMMENTS.contains(last.getElementType()))) {
                last = last.getTreePrev();
            }
            if (last == null) return true;
            IElementType lastType = last.getElementType();
            return lastType == THEN || lastType == DO || lastType == ELSE || lastType == TRY || last instanceof com.intellij.psi.PsiErrorElement;
        }
        return super.isIncomplete();
    }

    @Override
    public boolean isLeaf() {
        return myNode.getFirstChildNode() == null;
    }
}
