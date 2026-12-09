package com.tscript.intellij.resolve;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Resolves {@code name} in {@code f(name = value)} to the parameter of the called function. */
public class TscriptNamedArgumentReference extends PsiReferenceBase<TscriptNamedArgument> {

    public TscriptNamedArgumentReference(@NotNull TscriptNamedArgument element, @NotNull TextRange range) {
        super(element, range);
    }

    @Override
    public @Nullable PsiElement resolve() {
        String name = myElement.getArgumentName();
        if (name == null) return null;
        for (TscriptParameter parameter : TscriptCallUtil.getCalledParameters(myElement)) {
            if (name.equals(parameter.getName())) return parameter;
        }
        return null;
    }

    @Override
    public boolean isSoft() {
        return TscriptCallUtil.resolveCalledFunction(myElement) == null;
    }

    @Override
    public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
        PsiElement id = myElement.getNameElement();
        if (id != null) id.replace(TscriptElementFactory.createIdentifier(myElement.getProject(), newElementName));
        return myElement;
    }
}
