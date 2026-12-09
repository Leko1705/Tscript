package com.tscript.intellij.psi;

import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.Nullable;

/** Helpers for declarations that may be members of a class or namespace. */
public final class TscriptMember {

    private TscriptMember() {
    }

    /** The class, enum or namespace that directly contains the given declaration. */
    public static @Nullable TscriptTypeDeclaration getContainingType(PsiElement element) {
        PsiElement declaration = element instanceof TscriptVariable ? element.getParent() : element;
        if (declaration == null) return null;
        PsiElement body = declaration.getParent();
        if (body == null) return null;
        var type = body.getNode().getElementType();
        if (type == TscriptElementTypes.CLASS_BODY || type == TscriptElementTypes.NAMESPACE_BODY
                || type == TscriptElementTypes.ENUM_BODY) {
            return (TscriptTypeDeclaration) body.getParent();
        }
        return null;
    }

    /** The visibility of a class member, determined by the preceding visibility label. */
    public static @Nullable TscriptVisibility getVisibility(PsiElement element) {
        PsiElement declaration = element instanceof TscriptVariable ? element.getParent() : element;
        TscriptTypeDeclaration type = getContainingType(element);
        if (type == null) return null;
        if (type instanceof TscriptNamespaceDeclaration || type instanceof TscriptEnumDeclaration) {
            return TscriptVisibility.PUBLIC;
        }
        for (PsiElement prev = declaration.getPrevSibling(); prev != null; prev = prev.getPrevSibling()) {
            if (prev.getNode().getElementType() == TscriptElementTypes.VISIBILITY_LABEL) {
                var keyword = prev.getFirstChild().getNode().getElementType();
                if (keyword == TscriptTokenTypes.PRIVATE) return TscriptVisibility.PRIVATE;
                if (keyword == TscriptTokenTypes.PROTECTED) return TscriptVisibility.PROTECTED;
                return TscriptVisibility.PUBLIC;
            }
        }
        return TscriptVisibility.PUBLIC;
    }

    /** Whether the declaration has the given keyword before its name (e.g. 'static', 'abstract'). */
    public static boolean hasModifier(PsiElement declaration, com.intellij.psi.tree.IElementType keyword) {
        for (PsiElement child = declaration.getFirstChild(); child != null; child = child.getNextSibling()) {
            var type = child.getNode().getElementType();
            if (type == keyword) return true;
            if (type == TscriptTokenTypes.IDENTIFIER) return false;
        }
        return false;
    }

    public static boolean isStatic(PsiElement element) {
        PsiElement declaration = element instanceof TscriptVariable ? element.getParent() : element;
        TscriptTypeDeclaration type = getContainingType(element);
        if (type instanceof TscriptNamespaceDeclaration || type instanceof TscriptEnumDeclaration) return true;
        return declaration != null && hasModifier(declaration, TscriptTokenTypes.STATIC);
    }

    public static @Nullable TscriptClassDeclaration getContainingClass(PsiElement element) {
        return PsiTreeUtil.getParentOfType(element, TscriptClassDeclaration.class);
    }
}
