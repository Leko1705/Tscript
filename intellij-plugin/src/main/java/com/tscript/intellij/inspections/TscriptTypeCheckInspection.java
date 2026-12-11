package com.tscript.intellij.inspections;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.intellij.resolve.TscriptCallUtil;
import com.tscript.intellij.types.TscriptType;
import com.tscript.intellij.types.TscriptTypeInference;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Warnings of the type analysis (the compiler ignores type hints):
 * <ul>
 *     <li>arguments whose type does not match the type hint of the parameter,</li>
 *     <li>arguments whose type lacks a member the called function uses on a parameter without type hint,</li>
 *     <li>returned values that do not match the result hint of the function and</li>
 *     <li>values assigned to variables with a type hint they do not match.</li>
 * </ul>
 * Only known types are checked: values of unknown type ({@code Any}) never cause warnings.
 */
public class TscriptTypeCheckInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        if (TscriptBuiltins.isBuiltinsFile(holder.getFile())) return PsiElementVisitor.EMPTY_VISITOR;
        return new PsiElementVisitor() {
            @Override
            public void visitElement(@NotNull PsiElement element) {
                if (element instanceof TscriptCallExpression call) checkCall(call, holder);
                else if (element.getNode().getElementType() == TscriptElementTypes.RETURN_STMT) checkReturn(element, holder);
                else if (element instanceof TscriptVariable variable) checkVariable(variable, holder);
                else if (element.getNode().getElementType() == TscriptElementTypes.ASSIGN_EXPR) checkAssignment(element, holder);
            }
        };
    }

    private static void checkCall(TscriptCallExpression call, ProblemsHolder holder) {
        TscriptArgumentList argumentList = call.getArgumentList();
        if (argumentList == null) return;
        PsiElement callee = call.getCallee();
        PsiElement called = callee instanceof TscriptReferenceExpression ref ? ref.resolveDeep() : null;
        List<TscriptParameter> parameters = TscriptCallUtil.getParameters(called);
        if (parameters.isEmpty()) return;

        List<PsiElement> arguments = argumentList.getArguments();
        for (int i = 0; i < arguments.size(); i++) {
            PsiElement argument = arguments.get(i);
            TscriptParameter parameter;
            PsiElement value = argument;
            if (argument instanceof TscriptNamedArgument named) {
                parameter = parameterNamed(parameters, named.getArgumentName());
                value = lastExpression(named);
            }
            else {
                parameter = i < parameters.size() ? parameters.get(i) : null;
            }
            if (parameter == null || value == null) continue;
            TscriptType actual = TscriptTypeInference.typeOf(value);
            if (actual.isAny()) continue;

            TscriptType expected = TscriptTypeInference.declaredType(parameter.getTypeHint());
            List<TscriptTypeDeclaration> wrong = actual.incompatibleAlternatives(expected);
            if (!wrong.isEmpty()) {
                holder.registerProblem(value, "Expected type '" + expected.getPresentableText() + "' for parameter '"
                        + parameter.getName() + "', got '" + actual.getPresentableText() + "'", ProblemHighlightType.WARNING);
                continue;
            }

            // members the function uses on the parameter (only without hint: a hint is the declared contract)
            if (parameter.getTypeHint() != null) continue;
            for (TscriptTypeInference.MemberUse use : TscriptTypeInference.memberUsesOn(parameter)) {
                String member = use.name();
                for (TscriptTypeDeclaration alternative : actual.getAlternatives()) {
                    // a value the type checks on the way to the use sort out (e.g. 'p != null') never gets there
                    java.util.Set<TscriptTypeDeclaration> arriving = com.tscript.intellij.types.TscriptTypeFilter.applyAll(
                            java.util.Set.of(alternative), use.filters());
                    if (arriving.stream().anyMatch(type -> !TscriptTypeInference.hasMember(type, member))) {
                        holder.registerProblem(value, "Type '" + alternative.getName() + "' has no member '" + member
                                + "' (used on parameter '" + parameter.getName() + "' of '" + nameOf(called) + "')",
                                ProblemHighlightType.WARNING);
                        return;
                    }
                }
            }
        }
    }

    private static void checkReturn(PsiElement statement, ProblemsHolder holder) {
        PsiElement owner = com.intellij.psi.util.PsiTreeUtil.getParentOfType(statement,
                TscriptFunctionDeclaration.class, TscriptLambdaExpression.class, TscriptConstructorDeclaration.class);
        TscriptTypeHint hint = owner instanceof TscriptFunctionDeclaration f ? f.getReturnTypeHint()
                : owner instanceof TscriptLambdaExpression l ? l.getReturnTypeHint() : null;
        if (hint == null) return;
        PsiElement value = lastExpression(statement);
        TscriptType actual = value == null ? TscriptTypeInference.builtin(statement, "Null") : TscriptTypeInference.typeOf(value);
        TscriptType expected = TscriptTypeInference.declaredType(hint);
        if (!actual.isAssignableTo(expected)) {
            holder.registerProblem(value == null ? statement : value, "Expected result type '" + expected.getPresentableText()
                    + "', got '" + actual.getPresentableText() + "'", ProblemHighlightType.WARNING);
        }
    }

    private static void checkVariable(TscriptVariable variable, ProblemsHolder holder) {
        TscriptTypeHint hint = variable.getTypeHint();
        PsiElement initializer = variable.getInitializer();
        if (hint == null || initializer == null) return;
        check(initializer, TscriptTypeInference.declaredType(hint), holder);
    }

    private static void checkAssignment(PsiElement assignment, ProblemsHolder holder) {
        PsiElement target = assignment.getFirstChild();
        if (!(target instanceof TscriptReferenceExpression ref)) return;
        if (assignment.getNode().findChildByType(TscriptTokenTypes.EQ_ASSIGN) == null) return;
        if (!(ref.resolveDeep() instanceof TscriptNamedElement declaration)) return;
        TscriptTypeHint hint = declaration instanceof TscriptVariable v ? v.getTypeHint()
                : declaration instanceof TscriptParameter p ? p.getTypeHint() : null;
        if (hint == null) return;
        PsiElement value = lastExpression(assignment);
        if (value != null && value != target) check(value, TscriptTypeInference.declaredType(hint), holder);
    }

    private static void check(PsiElement value, TscriptType expected, ProblemsHolder holder) {
        TscriptType actual = TscriptTypeInference.typeOf(value);
        if (!actual.isAssignableTo(expected)) {
            holder.registerProblem(value, "Expected type '" + expected.getPresentableText() + "', got '"
                    + actual.getPresentableText() + "'", ProblemHighlightType.WARNING);
        }
    }

    private static TscriptParameter parameterNamed(List<TscriptParameter> parameters, String name) {
        for (TscriptParameter parameter : parameters) {
            if (Objects.equals(parameter.getName(), name)) return parameter;
        }
        return null;
    }

    private static PsiElement lastExpression(PsiElement element) {
        for (PsiElement child = element.getLastChild(); child != null; child = child.getPrevSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }

    private static String nameOf(PsiElement called) {
        return called instanceof TscriptNamedElement named && named.getName() != null ? named.getName() : "function";
    }
}
