package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

/**
 * A variable definition. It is used for {@code var}/{@code const} declarations, for loop variables
 * ({@code for var i in ...}) and exception variables ({@code catch var e do ...}).
 */
public class TscriptVariable extends TscriptNamedElementImpl {

    public TscriptVariable(@NotNull ASTNode node) {
        super(node);
    }

    /** The type hint ({@code x: Integer}) or null. */
    public @Nullable TscriptTypeHint getTypeHint() {
        return TscriptTypeHint.of(this);
    }

    public boolean isConstant() {
        PsiElement parent = getParent();
        if (parent != null && parent.getNode().getElementType() == TscriptElementTypes.VAR_DECL_STMT) {
            return parent.getNode().findChildByType(TscriptTokenTypes.CONST) != null;
        }
        // 'catch const e do'
        PsiElement prev = getPrevSibling();
        while (prev != null && prev.getNode().getElementType() == TscriptTokenTypes.WHITE_SPACE) prev = prev.getPrevSibling();
        return prev != null && prev.getNode().getElementType() == TscriptTokenTypes.CONST;
    }

    public boolean isField() {
        return getParent() != null && getParent().getNode().getElementType() == TscriptElementTypes.VAR_DECL_STMT
                && TscriptMember.getContainingType(this) != null;
    }

    public boolean isStatic() {
        return isField() && TscriptMember.isStatic(this);
    }

    public boolean isGlobal() {
        return getParent() != null && getParent().getNode().getElementType() == TscriptElementTypes.VAR_DECL_STMT
                && getParent().getParent() instanceof TscriptFile;
    }

    public boolean isLoopVariable() {
        return getParent() != null && getParent().getNode().getElementType() == TscriptElementTypes.FOR_STMT;
    }

    public boolean isCatchVariable() {
        return getParent() != null && getParent().getNode().getElementType() == TscriptElementTypes.TRY_STMT;
    }

    public @Nullable PsiElement getInitializer() {
        for (PsiElement child = getLastChild(); child != null; child = child.getPrevSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }

    @Override
    public String getKindName() {
        if (isField()) return isConstant() ? "constant field" : "field";
        if (isGlobal()) return isConstant() ? "global constant" : "global variable";
        return isConstant() ? "constant" : "variable";
    }

    @Override
    public Icon getElementIcon() {
        if (isConstant()) return TscriptIcons.CONSTANT;
        if (isField()) return TscriptIcons.FIELD;
        return TscriptIcons.VARIABLE;
    }
}
