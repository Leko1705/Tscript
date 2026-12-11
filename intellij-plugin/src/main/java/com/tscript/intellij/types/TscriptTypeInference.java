package com.tscript.intellij.types;

import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * The type analysis of the IDE (the compiler ignores type hints). Types come from type hints,
 * literals, constructor calls and the results of functions; the result type of a function
 * without hint is inferred from its return statements (a function that can end without return
 * statement returns null). Everything else is {@link TscriptType#ANY}.
 */
public final class TscriptTypeInference {

    /** The elements whose type is being inferred on this thread (recursion guard). */
    private static final ThreadLocal<Set<PsiElement>> IN_PROGRESS = ThreadLocal.withInitial(HashSet::new);

    private TscriptTypeInference() {
    }

    // ------------------------------------------------------------------------------- expressions

    /** The type of an expression. */
    public static @NotNull TscriptType typeOf(@Nullable PsiElement expression) {
        if (expression == null) return TscriptType.ANY;
        // inside a function whose flow analysis is running, types depend on the state of the analysis
        if (TscriptFlowAnalysis.isAnalyzing(expression)) return guarded(expression, () -> compute(expression));
        return guarded(expression, () -> CachedValuesManager.getCachedValue(expression, () ->
                CachedValueProvider.Result.create(compute(expression), PsiModificationTracker.MODIFICATION_COUNT)));
    }

    private static TscriptType guarded(PsiElement element, java.util.function.Supplier<TscriptType> computation) {
        Set<PsiElement> inProgress = IN_PROGRESS.get();
        if (!inProgress.add(element)) return TscriptType.ANY;
        try {
            return computation.get();
        }
        finally {
            inProgress.remove(element);
        }
    }

    private static TscriptType compute(PsiElement expression) {
        IElementType type = expression.getNode().getElementType();
        if (type == TscriptElementTypes.LITERAL_EXPR) {
            IElementType literal = expression.getFirstChild().getNode().getElementType();
            if (literal == TscriptTokenTypes.STRING) return builtin(expression, "String");
            if (literal == TscriptTokenTypes.INTEGER) return builtin(expression, "Integer");
            if (literal == TscriptTokenTypes.FLOAT) return builtin(expression, "Real");
            if (literal == TscriptTokenTypes.TRUE || literal == TscriptTokenTypes.FALSE) return builtin(expression, "Boolean");
            if (literal == TscriptTokenTypes.NULL) return builtin(expression, "Null");
            return TscriptType.ANY;
        }
        if (type == TscriptElementTypes.ARRAY_LITERAL) return builtin(expression, "Array");
        if (type == TscriptElementTypes.DICT_LITERAL) return builtin(expression, "Dictionary");
        if (type == TscriptElementTypes.RANGE_EXPR) return builtin(expression, "Range");
        if (type == TscriptElementTypes.LAMBDA_EXPR) return builtin(expression, "Function");
        if (type == TscriptElementTypes.THIS_EXPR) return TscriptType.of(TscriptMember.getContainingClass(expression));
        if (type == TscriptElementTypes.PAREN_EXPR) return typeOf(firstExpression(expression));
        if (type == TscriptElementTypes.ASSIGN_EXPR) {
            List<PsiElement> operands = expressions(expression);
            PsiElement operator = operator(expression);
            if (operator != null && operator.getNode().getElementType() == TscriptTokenTypes.EQ_ASSIGN && operands.size() == 2)
                return typeOf(operands.get(1));
            return TscriptType.ANY;
        }
        if (type == TscriptElementTypes.BINARY_EXPR) return binary(expression);
        if (type == TscriptElementTypes.PREFIX_EXPR) return prefix(expression);
        if (type == TscriptElementTypes.INDEX_EXPR) {
            List<PsiElement> operands = expressions(expression);
            if (operands.size() == 2 && isBuiltin(typeOf(operands.get(0)), "String")) {
                return isBuiltin(typeOf(operands.get(1)), "Range") ? builtin(expression, "String") : builtin(expression, "Integer");
            }
            return TscriptType.ANY;
        }
        if (expression instanceof TscriptReferenceExpression ref) {
            PsiElement target = ref.resolveDeep();
            // parameters and local variables: the type where they are read (after assignments and type checks)
            TscriptType flow = TscriptFlowAnalysis.typeAt(ref, target);
            return flow != null ? flow : typeOfValue(ref, target);
        }
        if (expression instanceof TscriptCallExpression call) return typeOfCall(call);
        return TscriptType.ANY;
    }

    /** The type of the value a reference refers to. */
    private static TscriptType typeOfValue(PsiElement context, @Nullable PsiElement target) {
        if (target instanceof TscriptTypeDeclaration && !(target instanceof TscriptNamespaceDeclaration)) return builtin(context, "Type");
        if (target instanceof TscriptFunctionDeclaration) return builtin(context, "Function");
        if (target instanceof TscriptEnumConstant constant) return TscriptType.of(TscriptMember.getContainingType(constant));
        if (target instanceof TscriptParameter parameter) {
            if (parameter.isClosure()) return parameter.getDefaultValue() != null ? typeOf(parameter.getDefaultValue()) : TscriptType.ANY;
            return declaredType(parameter.getTypeHint());
        }
        if (target instanceof TscriptVariable variable) return typeOfVariable(variable);
        return TscriptType.ANY;
    }

    /**
     * The type of a variable: its hint, otherwise the union of the types of all values assigned
     * to it (the initializer, null for a local variable without initializer, and the '='
     * assignments, also 'this.x = ...' in the constructor). A field without initializer that is
     * never assigned is Any.
     */
    public static @NotNull TscriptType typeOfVariable(@NotNull TscriptVariable variable) {
        TscriptTypeHint hint = variable.getTypeHint();
        if (hint != null) return declaredType(hint);
        if (variable.isLoopVariable() || variable.isCatchVariable()) return TscriptType.ANY;
        return guarded(variable, () -> CachedValuesManager.getCachedValue(variable, () ->
                CachedValueProvider.Result.create(computeVariableType(variable), PsiModificationTracker.MODIFICATION_COUNT)));
    }

    private static TscriptType computeVariableType(TscriptVariable variable) {
        List<TscriptType> types = new ArrayList<>();
        PsiElement initializer = variable.getInitializer();
        // the null of a field without initializer is only a placeholder until the constructor (or
        // another method) assigns the real value, so like in PyCharm only the assigned values count
        // an initializer the constructor always overwrites before it is used does not count either
        if (initializer != null && !TscriptFieldInitialization.isInitializerOverwritten(variable)) types.add(typeOf(initializer));
        else if (!variable.isField()) types.add(builtin(variable, "Null"));
        PsiElement scope = variable.isField() ? variable.getContainingFile()
                : PsiTreeUtil.getParentOfType(variable, TscriptFunctionDeclaration.class, TscriptLambdaExpression.class,
                TscriptConstructorDeclaration.class);
        if (scope == null) scope = variable.getContainingFile();
        for (PsiElement assignment : PsiTreeUtil.findChildrenOfType(scope, TscriptPsiElement.class)) {
            if (assignment.getNode().getElementType() != TscriptElementTypes.ASSIGN_EXPR) continue;
            List<PsiElement> operands = expressions(assignment);
            if (operands.isEmpty() || !(operands.get(0) instanceof TscriptReferenceExpression target)) continue;
            String name = target.getReferenceName();
            if (name == null || !name.equals(variable.getName()) || target.resolveDeep() != variable) continue;
            PsiElement operator = operator(assignment);
            if (operator == null || operator.getNode().getElementType() != TscriptTokenTypes.EQ_ASSIGN || operands.size() < 2)
                return TscriptType.ANY;
            types.add(typeOf(operands.get(1)));
        }
        // a field that is never assigned in the file may be set from anywhere (e.g. another module)
        return TscriptType.union(types);
    }

    private static TscriptType typeOfCall(TscriptCallExpression call) {
        PsiElement callee = call.getCallee();
        PsiElement target = callee instanceof TscriptReferenceExpression ref ? ref.resolveDeep() : null;
        if (target instanceof TscriptClassDeclaration cls) {
            // Type(x) is the type of x, the other builtin constructors convert to their type
            return TscriptType.of(cls);
        }
        if (target instanceof TscriptFunctionDeclaration function) return resultType(function);
        if (callee != null && callee.getNode().getElementType() == TscriptElementTypes.LAMBDA_EXPR)
            return resultType((TscriptLambdaExpression) callee);
        return TscriptType.ANY;
    }

    private static TscriptType binary(PsiElement expression) {
        List<PsiElement> operands = expressions(expression);
        PsiElement operatorElement = operator(expression);
        if (operands.size() != 2 || operatorElement == null) return TscriptType.ANY;
        IElementType operator = operatorElement.getNode().getElementType();
        if (operator == TscriptTokenTypes.EQUALS || operator == TscriptTokenTypes.NOT_EQUALS
                || operator == TscriptTokenTypes.LESS || operator == TscriptTokenTypes.GREATER
                || operator == TscriptTokenTypes.LESS_EQ || operator == TscriptTokenTypes.GREATER_EQ
                || operator == TscriptTokenTypes.TYPEOF) {
            return builtin(expression, "Boolean");
        }
        TscriptType left = typeOf(operands.get(0));
        TscriptType right = typeOf(operands.get(1));
        if (operator == TscriptTokenTypes.AND || operator == TscriptTokenTypes.OR || operator == TscriptTokenTypes.XOR) {
            if (isBuiltin(left, "Boolean") && isBuiltin(right, "Boolean")) return builtin(expression, "Boolean");
            if (isBuiltin(left, "Integer") && isBuiltin(right, "Integer")) return builtin(expression, "Integer");
            return TscriptType.ANY;
        }
        if (operator == TscriptTokenTypes.PLUS && (isBuiltin(left, "String") || isBuiltin(right, "String")))
            return builtin(expression, "String");
        boolean leftInt = isBuiltin(left, "Integer"), rightInt = isBuiltin(right, "Integer");
        boolean leftNumber = leftInt || isBuiltin(left, "Real"), rightNumber = rightInt || isBuiltin(right, "Real");
        if (!leftNumber || !rightNumber) return TscriptType.ANY;
        if (operator == TscriptTokenTypes.DIV) return builtin(expression, "Real");
        if (operator == TscriptTokenTypes.POW) {
            // a negative exponent gives a Real
            return leftInt && rightInt ? TscriptType.union(builtin(expression, "Integer"), builtin(expression, "Real"))
                    : builtin(expression, "Real");
        }
        if (operator == TscriptTokenTypes.SHIFT_AL || operator == TscriptTokenTypes.SHIFT_AR || operator == TscriptTokenTypes.SHIFT_LR)
            return builtin(expression, "Integer");
        return leftInt && rightInt ? builtin(expression, "Integer") : builtin(expression, "Real");
    }

    private static TscriptType prefix(PsiElement expression) {
        PsiElement operatorElement = expression.getFirstChild();
        List<PsiElement> operands = expressions(expression);
        if (operatorElement == null || operands.isEmpty()) return TscriptType.ANY;
        IElementType operator = operatorElement.getNode().getElementType();
        TscriptType operand = typeOf(operands.get(0));
        if (operator == TscriptTokenTypes.TYPEOF) return builtin(expression, "Type");
        if (operator == TscriptTokenTypes.NOT) {
            if (isBuiltin(operand, "Boolean") || isBuiltin(operand, "Integer")) return operand;
            return TscriptType.ANY;
        }
        if (isBuiltin(operand, "Integer") || isBuiltin(operand, "Real")) return operand;
        return TscriptType.ANY;
    }

    // ------------------------------------------------------------------------------- functions

    /** The result type of a function: its hint or the inferred type. */
    public static @NotNull TscriptType resultType(@NotNull TscriptParametersOwner function) {
        TscriptTypeHint hint = function instanceof TscriptFunctionDeclaration f ? f.getReturnTypeHint()
                : function instanceof TscriptLambdaExpression l ? l.getReturnTypeHint() : null;
        if (hint != null) return declaredType(hint);
        return inferredResultType(function);
    }

    /** The result type inferred from the body of the function (ignoring its hint). */
    public static @NotNull TscriptType inferredResultType(@NotNull TscriptParametersOwner function) {
        if (function instanceof TscriptFunctionDeclaration f && (f.isNative() || f.isAbstract() || f.getBody() == null))
            return TscriptType.ANY;
        return guarded(function, () -> CachedValuesManager.getCachedValue(function, () ->
                CachedValueProvider.Result.create(computeResultType(function), PsiModificationTracker.MODIFICATION_COUNT)));
    }

    private static TscriptType computeResultType(TscriptParametersOwner function) {
        TscriptBlock body = function instanceof TscriptFunctionDeclaration f ? f.getBody()
                : function instanceof TscriptLambdaExpression l ? l.getBody() : null;
        if (body == null) return TscriptType.ANY;
        List<TscriptType> types = new ArrayList<>();
        for (PsiElement ret : returnStatements(body)) {
            PsiElement value = firstExpression(ret);
            types.add(value == null ? builtin(body, "Null") : typeOf(value));
        }
        if (completesNormally(body)) types.add(builtin(body, "Null"));
        return types.isEmpty() ? builtin(body, "Null") : TscriptType.union(types);
    }

    /** The return statements of a body (not those of nested functions and lambdas). */
    public static @NotNull List<PsiElement> returnStatements(@NotNull PsiElement body) {
        List<PsiElement> result = new ArrayList<>();
        collectReturns(body, result);
        return result;
    }

    private static void collectReturns(PsiElement element, List<PsiElement> result) {
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            IElementType type = child.getNode().getElementType();
            if (type == TscriptElementTypes.RETURN_STMT) result.add(child);
            else if (type == TscriptElementTypes.FUNCTION_DECL || type == TscriptElementTypes.LAMBDA_EXPR
                    || type == TscriptElementTypes.CLASS_DECL || type == TscriptElementTypes.NAMESPACE_DECL) continue;
            else collectReturns(child, result);
        }
    }

    /** Whether execution can reach the end of the statement (an approximation). */
    static boolean completesNormally(PsiElement statement) {
        IElementType type = statement.getNode().getElementType();
        if (type == TscriptElementTypes.RETURN_STMT || type == TscriptElementTypes.THROW_STMT) return false;
        if (type == TscriptElementTypes.BLOCK) {
            for (PsiElement child : statements(statement)) {
                if (!completesNormally(child)) return false;
            }
            return true;
        }
        if (type == TscriptElementTypes.IF_STMT) {
            List<PsiElement> branches = statements(statement);
            boolean hasElse = statement.getNode().findChildByType(TscriptTokenTypes.ELSE) != null;
            if (!hasElse || branches.size() < 2) return true;
            return completesNormally(branches.get(0)) || completesNormally(branches.get(1));
        }
        if (type == TscriptElementTypes.TRY_STMT) {
            List<PsiElement> parts = statements(statement);
            for (PsiElement part : parts) {
                if (completesNormally(part)) return true;
            }
            return parts.isEmpty();
        }
        return true;
    }

    // ------------------------------------------------------------------------------- type hints

    /** The type a hint declares (null: Any). Unknown type names are Any. */
    public static @NotNull TscriptType declaredType(@Nullable TscriptTypeHint hint) {
        if (hint == null) return TscriptType.ANY;
        List<TscriptType> alternatives = new ArrayList<>();
        for (PsiElement alternative : hint.getAlternatives()) {
            if (alternative instanceof TscriptReferenceExpression ref) {
                if (ref.getQualifier() == null && TscriptTypeHint.ANY.equals(ref.getReferenceName())) return TscriptType.ANY;
                PsiElement target = ref.resolveDeep();
                if (!(target instanceof TscriptTypeDeclaration declaration) || target instanceof TscriptNamespaceDeclaration)
                    return TscriptType.ANY;
                alternatives.add(TscriptType.of(declaration));
            }
            else {
                alternatives.add(builtin(hint, "Null"));
            }
        }
        return TscriptType.union(alternatives);
    }

    // ------------------------------------------------------------------------------- members

    /**
     * A member the function uses on a parameter ({@code p.name}).
     *
     * @param paths the type checks the passed value went through to get to the use (e.g.
     *              {@code p != null}), one set for each way there: a passed value that does not
     *              pass all checks of one of them never gets there
     */
    public record MemberUse(@NotNull String name, @NotNull Set<Set<TscriptTypeFilter>> paths) {
    }

    /**
     * The members a function uses on a parameter: {@code p.name} directly on the parameter, where
     * it still holds the passed value (not after an assignment to it).
     */
    public static @NotNull List<MemberUse> memberUsesOn(@NotNull TscriptParameter parameter) {
        PsiElement owner = parameter.getParent() == null ? null : parameter.getParent().getParent();
        TscriptBlock body = owner instanceof TscriptFunctionDeclaration f ? f.getBody()
                : owner instanceof TscriptLambdaExpression l ? l.getBody()
                : owner instanceof TscriptConstructorDeclaration c ? PsiTreeUtil.getChildOfType(c, TscriptBlock.class) : null;
        if (body == null) return List.of();
        List<MemberUse> result = new ArrayList<>();
        for (TscriptReferenceExpression ref : PsiTreeUtil.findChildrenOfType(body, TscriptReferenceExpression.class)) {
            if (!(ref.getQualifier() instanceof TscriptReferenceExpression qualifier) || qualifier.getQualifier() != null) continue;
            if (!Objects.equals(qualifier.getReferenceName(), parameter.getName())) continue;
            if (qualifier.resolveDeep() != parameter || ref.getReferenceName() == null) continue;
            TscriptFlowValue value = TscriptFlowAnalysis.valueAt(qualifier, parameter);
            if (value == null) result.add(new MemberUse(ref.getReferenceName(), Set.of(Set.of())));
            else if (value.entryPaths() != null) result.add(new MemberUse(ref.getReferenceName(), value.entryPaths()));
            // otherwise the parameter holds an assigned value there
        }
        return result;
    }

    /** Whether instances of the type have a member with the given name (also inherited). */
    public static boolean hasMember(@NotNull TscriptTypeDeclaration type, @NotNull String name) {
        Set<TscriptTypeDeclaration> visited = new HashSet<>();
        for (TscriptTypeDeclaration current = type; current != null && visited.add(current); ) {
            for (TscriptNamedElement member : current.getMembers()) {
                if (name.equals(member.getName())) return true;
            }
            if (!(current instanceof TscriptClassDeclaration cls)) break;
            if (cls.getSuperClassReference() != null && cls.getSuperClass() == null) return true; // unknown super class
            current = cls.getSuperClass();
        }
        return false;
    }

    // ------------------------------------------------------------------------------- utilities

    /** The inferred result type of a function without result hint as text, or null. */
    public static @Nullable String inferredResultText(@NotNull PsiElement element) {
        if (element instanceof TscriptFunctionDeclaration f && f.getReturnTypeHint() == null && f.getBody() != null
                && !f.isNative() && !f.isAbstract()) {
            return inferredResultType(f).getPresentableText();
        }
        return null;
    }

    /**
     * The type the IDE infers for a declaration without hint as text, or null: the result type of
     * a function, the type of a variable or field.
     */
    public static @Nullable String inferredTypeText(@NotNull PsiElement element) {
        if (element instanceof TscriptVariable variable && variable.getTypeHint() == null)
            return typeOfVariable(variable).getPresentableText();
        return inferredResultText(element);
    }

    public static boolean isBuiltin(@NotNull TscriptTypeDeclaration type) {
        return TscriptBuiltins.isBuiltinsFile(type.getContainingFile());
    }

    static boolean isBuiltin(TscriptType type, String name) {
        TscriptTypeDeclaration single = type.single();
        return single != null && name.equals(single.getName()) && isBuiltin(single);
    }

    /** The builtin type (prelude class) with the given name. */
    public static @NotNull TscriptType builtin(@NotNull PsiElement context, @NotNull String name) {
        TscriptFile builtins = TscriptBuiltins.getFile(context.getProject());
        if (builtins == null) return TscriptType.ANY;
        for (TscriptNamedElement declaration : builtins.getDeclarations()) {
            if (declaration instanceof TscriptClassDeclaration cls && name.equals(cls.getName())) return TscriptType.of(cls);
        }
        return TscriptType.ANY;
    }

    private static @Nullable PsiElement firstExpression(PsiElement element) {
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) return child;
        }
        return null;
    }

    static List<PsiElement> expressions(PsiElement element) {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) result.add(child);
        }
        return result;
    }

    private static List<PsiElement> statements(PsiElement element) {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptElementTypes.STATEMENTS.contains(child.getNode().getElementType())) result.add(child);
        }
        return result;
    }

    private static @Nullable PsiElement operator(PsiElement expression) {
        for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
            IElementType type = child.getNode().getElementType();
            if (TscriptTokenTypes.OPERATORS.contains(type) || type == TscriptTokenTypes.AND || type == TscriptTokenTypes.OR
                    || type == TscriptTokenTypes.XOR || type == TscriptTokenTypes.TYPEOF) return child;
        }
        return null;
    }
}
