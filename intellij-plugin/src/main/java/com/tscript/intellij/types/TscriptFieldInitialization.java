package com.tscript.intellij.types;

import com.intellij.psi.PsiElement;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds field initializers whose value is never used: the constructor always assigns the field
 * ({@code this.x = ...} or {@code x = ...} as one of its top level statements) before anything can
 * read it. Before that assignment (and in its right side) the constructor must not read the field,
 * call methods of the object, pass {@code this} on or return, since all of these could see the
 * initial value. The initializer must not have side effects (calls), so that removing it changes
 * nothing.
 */
public final class TscriptFieldInitialization {

    /** The fields being checked on this thread (recursion guard: resolving may infer types). */
    private static final ThreadLocal<Set<PsiElement>> IN_PROGRESS = ThreadLocal.withInitial(HashSet::new);

    private TscriptFieldInitialization() {
    }

    /** Whether the initializer of the field is always overwritten by the constructor before it is used. */
    public static boolean isInitializerOverwritten(@NotNull TscriptVariable field) {
        if (!field.isField() || field.isStatic() || field.isConstant() || field.getInitializer() == null) return false;
        Set<PsiElement> inProgress = IN_PROGRESS.get();
        if (!inProgress.add(field)) return false;
        try {
            return CachedValuesManager.getCachedValue(field, () ->
                    CachedValueProvider.Result.create(compute(field), PsiModificationTracker.MODIFICATION_COUNT));
        }
        finally {
            inProgress.remove(field);
        }
    }

    /** The assignment in the constructor that overwrites the initializer of the field, or null. */
    public static @Nullable PsiElement overwritingAssignment(@NotNull TscriptVariable field) {
        if (!isInitializerOverwritten(field)) return null;
        TscriptBlock body = constructorBody(field);
        if (body == null) return null;
        for (PsiElement statement : statements(body)) {
            PsiElement assignment = assignmentTo(statement, field);
            if (assignment != null) return assignment;
        }
        return null;
    }

    private static boolean compute(TscriptVariable field) {
        PsiElement initializer = field.getInitializer();
        if (initializer == null || hasCalls(initializer)) return false;
        TscriptBlock body = constructorBody(field);
        if (body == null) return false;
        for (PsiElement statement : statements(body)) {
            PsiElement assignment = assignmentTo(statement, field);
            if (assignment != null) {
                List<PsiElement> operands = TscriptTypeInference.expressions(assignment);
                return operands.size() == 2 && canNotSeeField(operands.get(1), field);
            }
            if (!canNotSeeField(statement, field)) return false;
        }
        return false;
    }

    private static @Nullable TscriptBlock constructorBody(TscriptVariable field) {
        if (!(TscriptMember.getContainingType(field) instanceof TscriptClassDeclaration cls)) return null;
        TscriptConstructorDeclaration constructor = cls.getConstructor();
        return constructor == null ? null : PsiTreeUtil.getChildOfType(constructor, TscriptBlock.class);
    }

    /** The '=' assignment to the field if the statement is one ({@code this.x = v;} or {@code x = v;}). */
    private static @Nullable PsiElement assignmentTo(PsiElement statement, TscriptVariable field) {
        if (!TscriptPsiUtil.isOfType(statement, TscriptElementTypes.EXPR_STMT)) return null;
        List<PsiElement> expressions = TscriptTypeInference.expressions(statement);
        if (expressions.size() != 1) return null;
        PsiElement assignment = expressions.get(0);
        if (!TscriptPsiUtil.isOfType(assignment, TscriptElementTypes.ASSIGN_EXPR)) return null;
        if (assignment.getNode().findChildByType(TscriptTokenTypes.EQ_ASSIGN) == null) return null;
        List<PsiElement> operands = TscriptTypeInference.expressions(assignment);
        if (operands.isEmpty() || !(operands.get(0) instanceof TscriptReferenceExpression target)) return null;
        PsiElement qualifier = target.getQualifier();
        if (qualifier != null && !TscriptPsiUtil.isOfType(qualifier, TscriptElementTypes.THIS_EXPR)) return null;
        if (!field.getName().equals(target.getReferenceName()) || target.resolveDeep() != field) return null;
        return assignment;
    }

    /**
     * Whether running the element can not observe the value of the field: it does not read it,
     * does not call methods of the object (they could read it), does not pass 'this' on and does
     * not return from the constructor. The bodies of lambdas do not run when they are created.
     */
    private static boolean canNotSeeField(PsiElement element, TscriptVariable field) {
        if (TscriptPsiUtil.isOfType(element, TscriptElementTypes.LAMBDA_EXPR)) return true;
        if (TscriptPsiUtil.isOfType(element, TscriptElementTypes.RETURN_STMT)) return false;
        if (TscriptPsiUtil.isOfType(element, TscriptElementTypes.THIS_EXPR)) {
            // only 'this.y' reading another field: 'this' alone or 'this.f()' may reach the field
            if (!(element.getParent() instanceof TscriptReferenceExpression ref) || ref.getQualifier() != element) return false;
            if (ref.getParent() instanceof TscriptCallExpression call && call.getCallee() == ref) return false;
            if (!(ref.resolveDeep() instanceof TscriptVariable)) return false;
        }
        if (element instanceof TscriptReferenceExpression ref && field.getName().equals(ref.getReferenceName())
                && ref.resolveDeep() == field) {
            return false;
        }
        if (element instanceof TscriptSuperExpression) return false;
        if (element instanceof TscriptCallExpression call && !isHarmlessCallee(call.getCallee())) return false;
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!canNotSeeField(child, field)) return false;
        }
        return true;
    }

    /**
     * Whether the called function can not reach the object under construction: a call of
     * something qualified by another object, namespace or module ({@code math.floor(x)}), a global
     * function, a builtin or a class. Methods of the object and unknown functions may reach it.
     */
    private static boolean isHarmlessCallee(@Nullable PsiElement callee) {
        if (!(callee instanceof TscriptReferenceExpression ref)) return false;
        PsiElement qualifier = ref.getQualifier();
        if (qualifier != null) return !TscriptPsiUtil.isOfType(qualifier, TscriptElementTypes.THIS_EXPR);
        PsiElement target = ref.resolveDeep();
        if (target instanceof TscriptTypeDeclaration) return true;
        return target instanceof TscriptFunctionDeclaration function && !function.isMethod();
    }

    /** Whether evaluating the expression calls a function (the bodies of lambdas do not run). */
    private static boolean hasCalls(PsiElement expression) {
        if (TscriptPsiUtil.isOfType(expression, TscriptElementTypes.LAMBDA_EXPR)) return false;
        if (expression instanceof TscriptCallExpression) return true;
        for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (hasCalls(child)) return true;
        }
        return false;
    }

    private static List<PsiElement> statements(PsiElement block) {
        List<PsiElement> result = new java.util.ArrayList<>();
        for (PsiElement child = block.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptElementTypes.STATEMENTS.contains(child.getNode().getElementType())) result.add(child);
        }
        return result;
    }
}
