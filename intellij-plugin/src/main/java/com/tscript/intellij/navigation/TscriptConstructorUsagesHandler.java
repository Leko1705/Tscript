package com.tscript.intellij.navigation;

import com.intellij.codeInsight.navigation.actions.GotoDeclarationHandler;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.DumbService;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.search.searches.ReferencesSearch;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Go to Declaration on the keyword {@code constructor} of a constructor definition leads to the
 * places that invoke it: the instantiations of its class ({@code C(...)}) and the
 * {@code : super(...)} calls of the constructors of direct subclasses.
 */
public class TscriptConstructorUsagesHandler implements GotoDeclarationHandler {

    @Override
    public PsiElement @Nullable [] getGotoDeclarationTargets(@Nullable PsiElement source, int offset, Editor editor) {
        if (source == null || source.getNode() == null || source.getNode().getElementType() != TscriptTokenTypes.CONSTRUCTOR) return null;
        if (!(source.getParent() instanceof TscriptConstructorDeclaration constructor)) return null;
        if (DumbService.isDumb(source.getProject())) return null;
        List<PsiElement> invocations = findInvocations(constructor);
        return invocations.isEmpty() ? null : invocations.toArray(PsiElement.EMPTY_ARRAY);
    }

    /**
     * @return the call expressions that instantiate the class of the constructor and the
     * {@code super(...)} calls of direct subclasses that call it, in file order
     */
    public static @NotNull List<PsiElement> findInvocations(@NotNull TscriptConstructorDeclaration constructor) {
        TscriptClassDeclaration cls = constructor.getContainingClass();
        if (cls == null) return List.of();
        Set<PsiElement> result = new LinkedHashSet<>();
        for (PsiReference reference : ReferencesSearch.search(cls, cls.getUseScope()).findAll()) {
            PsiElement element = reference.getElement();
            // C(...) or module.C(...)
            if (element instanceof TscriptReferenceExpression ref
                    && ref.getParent() instanceof TscriptCallExpression call && call.getCallee() == ref) {
                result.add(call);
                continue;
            }
            // class D : C { constructor() : super(...) }
            TscriptClassDeclaration subclass = PsiTreeUtil.getParentOfType(element, TscriptClassDeclaration.class);
            if (subclass != null && subclass != cls && PsiTreeUtil.isAncestor(subclass.getSuperClassReference(), element, false)) {
                TscriptConstructorDeclaration subConstructor = subclass.getConstructor();
                if (subConstructor == null) continue;
                for (TscriptSuperConstructorCall superCall : PsiTreeUtil.findChildrenOfType(subConstructor, TscriptSuperConstructorCall.class)) {
                    if (superCall.resolveCalled() == constructor) result.add(superCall);
                }
            }
        }
        List<PsiElement> sorted = new ArrayList<>(result);
        sorted.sort(Comparator.comparing((PsiElement e) -> e.getContainingFile().getName())
                .thenComparingInt(PsiElement::getTextOffset));
        return sorted;
    }
}
