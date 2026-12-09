package com.tscript.intellij.resolve;

import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class TscriptCallUtil {

    private TscriptCallUtil() {
    }

    /**
     * The function, class (constructor call) or constructor (super constructor call) called by the
     * call that contains the given element in its argument list.
     */
    public static @Nullable PsiElement resolveCalledFunction(@NotNull PsiElement elementInArguments) {
        TscriptArgumentList arguments = PsiTreeUtil.getParentOfType(elementInArguments, TscriptArgumentList.class, false);
        if (arguments == null) return null;
        PsiElement parent = arguments.getParent();
        if (parent instanceof TscriptCallExpression call) {
            PsiElement callee = call.getCallee();
            if (callee instanceof TscriptReferenceExpression ref) return ref.resolveDeep();
            if (callee instanceof TscriptSuperExpression sup && sup.getReference() != null) return sup.getReference().resolve();
            return null;
        }
        if (parent != null && parent.getNode().getElementType() == TscriptElementTypes.SUPER_CONSTRUCTOR_CALL) {
            TscriptClassDeclaration cls = TscriptMember.getContainingClass(parent);
            return cls == null ? null : cls.getSuperClass();
        }
        return null;
    }

    public static @NotNull List<TscriptParameter> getParameters(@Nullable PsiElement called) {
        if (called instanceof TscriptClassDeclaration cls) {
            java.util.Set<TscriptClassDeclaration> visited = new java.util.HashSet<>();
            for (TscriptClassDeclaration c = cls; c != null && visited.add(c); c = c.getSuperClass()) {
                TscriptConstructorDeclaration constructor = c.getConstructor();
                if (constructor != null) return constructor.getParameters();
            }
            return List.of();
        }
        if (called instanceof TscriptParametersOwner owner) return owner.getParameters();
        return List.of();
    }

    public static @NotNull List<TscriptParameter> getCalledParameters(@NotNull PsiElement elementInArguments) {
        return getParameters(resolveCalledFunction(elementInArguments));
    }
}
