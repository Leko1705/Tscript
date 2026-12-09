package com.tscript.intellij.resolve;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.psi.impl.source.resolve.ResolveCache;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reference of a {@link TscriptReferenceExpression} or {@link TscriptSuperExpression}. */
public class TscriptReference extends PsiReferenceBase<TscriptPsiElement> {

    private static final ResolveCache.AbstractResolver<TscriptReference, PsiElement> RESOLVER =
            (ref, incompleteCode) -> TscriptResolveUtil.resolve(ref.getElement());

    public TscriptReference(@NotNull TscriptPsiElement element, @NotNull TextRange range) {
        super(element, range);
    }

    @Override
    public @Nullable PsiElement resolve() {
        return ResolveCache.getInstance(myElement.getProject()).resolveWithCaching(this, RESOLVER, false, false);
    }

    /**
     * Member accesses on expressions whose type is unknown can not be resolved statically
     * (Tscript is dynamically typed), so they are not reported as errors.
     */
    @Override
    public boolean isSoft() {
        if (myElement instanceof TscriptReferenceExpression ref && ref.getQualifier() != null) {
            PsiElement container = TscriptResolveUtil.inferContainer(ref.getQualifier(), 0);
            return container == null || container instanceof TscriptClassDeclaration cls && TscriptResolveUtil.hasIncompleteHierarchy(cls);
        }
        // names may be inherited from a super class that can not be resolved (e.g. from a module outside the project)
        for (TscriptClassDeclaration cls = TscriptMember.getContainingClass(myElement); cls != null;
             cls = TscriptMember.getContainingClass(cls)) {
            if (TscriptResolveUtil.hasIncompleteHierarchy(cls)) return true;
        }
        return false;
    }

    @Override
    public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
        PsiElement id = myElement.findElementAt(getRangeInElement().getStartOffset());
        if (id == null) throw new IncorrectOperationException("No identifier");
        String name = newElementName;
        // renaming a module 'a.b' to 'a.c' only changes the last segment
        if (name.contains(".")) name = name.substring(name.lastIndexOf('.') + 1);
        id.replace(TscriptElementFactory.createIdentifier(myElement.getProject(), name));
        return myElement;
    }

    @Override
    public Object @NotNull [] getVariants() {
        return EMPTY_ARRAY; // see TscriptCompletionContributor
    }
}
