package com.tscript.intellij.psi;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IElementType;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class TscriptPsiUtil {

    private TscriptPsiUtil() {
    }

    /**
     * Adds the declarations introduced by the given statement (function, class, enum, namespace
     * or the variables of a var/const statement) to the list.
     */
    public static void collectDeclarations(@NotNull PsiElement statement, @NotNull List<? super TscriptNamedElement> result) {
        if (statement instanceof TscriptFunctionDeclaration || statement instanceof TscriptTypeDeclaration
                || statement instanceof TscriptEnumConstant) {
            result.add((TscriptNamedElement) statement);
        }
        else if (statement.getNode() != null && statement.getNode().getElementType() == TscriptElementTypes.VAR_DECL_STMT) {
            for (PsiElement child = statement.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (child instanceof TscriptVariable variable) result.add(variable);
            }
        }
    }

    /**
     * Returns the function, constructor, lambda or block that limits the visibility of a local
     * declaration, or null if the declaration is global or a member.
     */
    public static @Nullable PsiElement getLocalScopeOwner(@NotNull PsiElement declaration) {
        if (declaration instanceof TscriptModuleDeclaration) return null;
        if (declaration instanceof TscriptParameter) {
            PsiElement list = declaration.getParent();
            return list == null ? null : list.getParent();
        }
        if (declaration instanceof TscriptVariable variable && (variable.isLoopVariable() || variable.isCatchVariable())) {
            return variable.getParent();
        }
        PsiElement statement = declaration instanceof TscriptVariable ? declaration.getParent() : declaration;
        if (statement == null) return null;
        PsiElement container = statement.getParent();
        if (container == null || container instanceof PsiFile) return null;
        IElementType type = container.getNode().getElementType();
        if (type == TscriptElementTypes.CLASS_BODY || type == TscriptElementTypes.NAMESPACE_BODY
                || type == TscriptElementTypes.ENUM_BODY) {
            return null;
        }
        return container;
    }

    /** Text like {@code foo(a, b)} or {@code Foo} for UI presentations. */
    public static @Nullable String getPresentableText(@NotNull TscriptNamedElement element) {
        String name = element.getName();
        if (element instanceof TscriptParametersOwner owner) {
            if (element instanceof TscriptFunctionDeclaration function && function.getParameterList() == null) {
                return name;
            }
            return name + "(" + parameterText(owner.getParameters()) + ")";
        }
        return name;
    }

    public static @NotNull String parameterText(@NotNull List<TscriptParameter> parameters) {
        StringBuilder sb = new StringBuilder();
        for (TscriptParameter parameter : parameters) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(parameterText(parameter));
        }
        return sb.toString();
    }

    public static @NotNull String parameterText(@NotNull TscriptParameter parameter) {
        StringBuilder sb = new StringBuilder();
        if (parameter.isConstant()) sb.append("const ");
        sb.append(parameter.getName());
        TscriptTypeHint hint = parameter.getTypeHint();
        if (hint != null) sb.append(": ").append(hint.getPresentableText());
        PsiElement defaultValue = parameter.getDefaultValue();
        if (defaultValue != null) sb.append(" = ").append(defaultValue.getText());
        return sb.toString();
    }

    public static boolean isOfType(@Nullable PsiElement element, @NotNull IElementType type) {
        return element != null && element.getNode() != null && element.getNode().getElementType() == type;
    }

    /**
     * The closure variables without value of lambdas ({@code function[x](...)}) that take the
     * value of the local variable or parameter: they have its name, and it is the nearest
     * declaration of that name where the lambda is created.
     */
    public static @NotNull java.util.List<TscriptParameter> implicitCaptures(@NotNull TscriptNamedElement declaration) {
        String name = declaration.getName();
        PsiElement scope = getLocalScopeOwner(declaration);
        if (name == null || scope == null) return java.util.List.of();
        java.util.List<TscriptParameter> result = new java.util.ArrayList<>();
        for (TscriptParameter closure : com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(scope, TscriptParameter.class)) {
            if (!closure.isClosure() || closure.getDefaultValue() != null || !name.equals(closure.getName())) continue;
            PsiElement lambda = getLocalScopeOwner(closure);
            if (lambda == null || lambda.getTextOffset() < declaration.getTextOffset()) continue;
            if (nearestDeclaration(name, lambda, scope) == declaration) result.add(closure);
        }
        return result;
    }

    /** The innermost local variable or parameter with the name that is visible where the element is. */
    private static @Nullable PsiElement nearestDeclaration(String name, PsiElement at, PsiElement scope) {
        PsiElement best = null, bestOwner = null;
        java.util.List<TscriptNamedElement> candidates = new java.util.ArrayList<>();
        candidates.addAll(com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(scope, TscriptVariable.class));
        candidates.addAll(com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(scope, TscriptParameter.class));
        if (scope instanceof TscriptParametersOwner owner) candidates.addAll(owner.getParameters());
        for (TscriptNamedElement candidate : candidates) {
            if (!name.equals(candidate.getName()) || candidate.getTextOffset() > at.getTextOffset()) continue;
            if (candidate instanceof TscriptParameter parameter && parameter.isClosure()) {
                // closure variables are only visible inside their own lambda
                if (getLocalScopeOwner(parameter) == at) continue;
            }
            PsiElement owner = getLocalScopeOwner(candidate);
            if (owner == null || !com.intellij.psi.util.PsiTreeUtil.isAncestor(owner, at, false)) continue;
            if (bestOwner == null || com.intellij.psi.util.PsiTreeUtil.isAncestor(bestOwner, owner, false)) {
                best = candidate;
                bestOwner = owner;
            }
        }
        return best;
    }
}
