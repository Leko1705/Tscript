package com.tscript.intellij.parser;

import com.intellij.lang.ASTFactory;
import com.intellij.psi.impl.source.tree.LeafElement;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptDocComment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Creates {@link TscriptDocComment}s for block comments. */
public class TscriptASTFactory extends ASTFactory {

    @Override
    public @Nullable LeafElement createLeaf(@NotNull IElementType type, @NotNull CharSequence text) {
        return type == TscriptTokenTypes.BLOCK_COMMENT ? new TscriptDocComment(type, text) : null;
    }
}
