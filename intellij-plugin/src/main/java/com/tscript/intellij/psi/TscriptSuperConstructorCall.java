package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceBase;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@code : super(...)} of a constructor. The keyword {@code super} refers to the constructor of the
 * direct super class, or to the super class itself if it declares no constructor (never to classes
 * further up: they are not called directly).
 */
public class TscriptSuperConstructorCall extends TscriptPsiElement {

    public TscriptSuperConstructorCall(@NotNull ASTNode node) {
        super(node);
    }

    public @Nullable PsiElement getSuperKeyword() {
        return findChildByType(TscriptTokenTypes.SUPER);
    }

    /** The called constructor, the super class without constructor, or null (no super class: native constructor). */
    public @Nullable PsiElement resolveCalled() {
        TscriptClassDeclaration cls = TscriptMember.getContainingClass(this);
        TscriptClassDeclaration superClass = cls == null ? null : cls.getSuperClass();
        if (superClass == null) return null;
        TscriptConstructorDeclaration constructor = superClass.getConstructor();
        return constructor != null ? constructor : superClass;
    }

    @Override
    public PsiReference getReference() {
        PsiElement keyword = getSuperKeyword();
        if (keyword == null) return null;
        return new PsiReferenceBase<>(this, TextRange.from(keyword.getStartOffsetInParent(), keyword.getTextLength()), true) {
            @Override
            public @Nullable PsiElement resolve() {
                return resolveCalled();
            }
        };
    }
}
