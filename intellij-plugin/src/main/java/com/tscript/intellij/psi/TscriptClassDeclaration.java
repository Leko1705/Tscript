package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

public class TscriptClassDeclaration extends TscriptNamedElementImpl implements TscriptTypeDeclaration {

    public TscriptClassDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    /** The reference to the super class in {@code class A : B}. */
    public @Nullable TscriptReferenceExpression getSuperClassReference() {
        return childOfType(TscriptReferenceExpression.class);
    }

    public @Nullable TscriptPsiElement getBody() {
        return (TscriptPsiElement) findChildByType(TscriptElementTypes.CLASS_BODY);
    }

    /** The super class declaration, if it can be resolved. */
    public @Nullable TscriptClassDeclaration getSuperClass() {
        TscriptReferenceExpression ref = getSuperClassReference();
        if (ref == null) return null;
        return ref.resolveDeep() instanceof TscriptClassDeclaration cls ? cls : null;
    }

    public boolean isNative() {
        return hasChild(TscriptTokenTypes.NATIVE);
    }

    public boolean isAbstract() {
        return hasChild(TscriptTokenTypes.ABSTRACT);
    }

    @Override
    public @NotNull List<TscriptNamedElement> getMembers() {
        List<TscriptNamedElement> result = new ArrayList<>();
        TscriptPsiElement body = getBody();
        if (body != null) {
            for (var child = body.getFirstChild(); child != null; child = child.getNextSibling()) {
                TscriptPsiUtil.collectDeclarations(child, result);
            }
        }
        return result;
    }

    public @Nullable TscriptConstructorDeclaration getConstructor() {
        TscriptPsiElement body = getBody();
        return body == null ? null : body.childOfType(TscriptConstructorDeclaration.class);
    }

    @Override
    public String getKindName() {
        return "class";
    }

    @Override
    public Icon getElementIcon() {
        return isAbstract() ? TscriptIcons.ABSTRACT_CLASS : TscriptIcons.CLASS;
    }
}
