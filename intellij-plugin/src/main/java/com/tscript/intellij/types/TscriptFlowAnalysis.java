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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Flow-sensitive types of the parameters and local variables of a function (also constructors
 * and lambdas): the type a variable has where it is read, after the assignments and type checks
 * on the way there. Type checks are {@code x != null}, {@code x == null}, {@code x typeof T},
 * {@code Type(x) == T} and {@code Type(x) != T} (also {@code typeof x == T}), combined with
 * {@code and}, {@code or} and {@code not}; they narrow the variable in the branches of if
 * statements and loops, in the right operand of {@code and}/{@code or}, and after statements
 * that leave the function or loop ({@code if x == null then return;}).
 * <p>
 * Each function is analyzed once (and again after a change of the code): one pass over its
 * statements, loops until their types do not change any more. Fields and global variables are
 * not analyzed, since calls may change them.
 */
public final class TscriptFlowAnalysis {

    /** How often a loop is analyzed before its variables are taken as Any (they normally settle after 2). */
    private static final int MAX_LOOP_PASSES = 6;

    /** The analyses running on this thread, innermost first. */
    private static final ThreadLocal<Deque<Analyzer>> ACTIVE = ThreadLocal.withInitial(ArrayDeque::new);

    private TscriptFlowAnalysis() {
    }

    // ------------------------------------------------------------------------------- public API

    /** The flow-sensitive type of a read of a parameter or local variable, or null if not known. */
    public static @Nullable TscriptType typeAt(@NotNull TscriptReferenceExpression ref, @Nullable PsiElement target) {
        TscriptFlowValue value = valueAt(ref, target);
        return value == null ? null : value.toType(entryType(target));
    }

    /** What the flow analysis knows about the variable where the reference reads it, or null. */
    public static @Nullable TscriptFlowValue valueAt(@NotNull TscriptReferenceExpression ref, @Nullable PsiElement target) {
        if (ref.getQualifier() != null || target == null) return null;
        PsiElement root = rootOf(ref);
        if (root == null || !isTracked(target, root)) return null;
        for (Analyzer running : ACTIVE.get()) {
            if (running.root != root) continue;
            // the analysis of this function is running: only the expression it evaluates right now has a state
            if (running.evaluating == null || running.state == null
                    || !PsiTreeUtil.isAncestor(running.evaluating, ref, false)) return null;
            return running.state.get(target);
        }
        return analyze(root).get(ref);
    }

    /**
     * Whether a flow analysis of a function containing the element is running on this thread:
     * types inside it must not be cached then, since they depend on the state of the analysis.
     */
    public static boolean isAnalyzing(@NotNull PsiElement element) {
        Deque<Analyzer> active = ACTIVE.get();
        if (active.isEmpty()) return false;
        for (Analyzer running : active) {
            if (PsiTreeUtil.isAncestor(running.root, element, false)) return true;
        }
        return false;
    }

    /** The function, constructor or lambda whose flow the element belongs to, or null (top level code). */
    public static @Nullable PsiElement rootOf(@NotNull PsiElement element) {
        return PsiTreeUtil.getParentOfType(element, TscriptFunctionDeclaration.class, TscriptLambdaExpression.class,
                TscriptConstructorDeclaration.class);
    }

    // ------------------------------------------------------------------------------- internals

    private static Map<TscriptReferenceExpression, TscriptFlowValue> analyze(PsiElement root) {
        return CachedValuesManager.getCachedValue(root, () -> CachedValueProvider.Result.create(
                new Analyzer(root).run(), PsiModificationTracker.MODIFICATION_COUNT));
    }

    /** Whether the variable is a parameter or local variable of the function. */
    private static boolean isTracked(PsiElement target, PsiElement root) {
        if (target instanceof TscriptParameter parameter) return TscriptPsiUtil.getLocalScopeOwner(parameter) == root;
        if (target instanceof TscriptVariable variable) {
            return !variable.isField() && !variable.isGlobal() && rootOf(variable) == root;
        }
        return false;
    }

    /** The type of the value the variable has when the function is called (parameters). */
    private static TscriptType entryType(PsiElement target) {
        if (target instanceof TscriptParameter parameter) {
            if (parameter.isClosure()) {
                return parameter.getDefaultValue() != null ? TscriptTypeInference.typeOf(parameter.getDefaultValue()) : TscriptType.ANY;
            }
            return TscriptTypeInference.declaredType(parameter.getTypeHint());
        }
        return TscriptType.ANY;
    }

    private static @Nullable PsiElement bodyOf(PsiElement root) {
        if (root instanceof TscriptFunctionDeclaration function) return function.getBody();
        if (root instanceof TscriptLambdaExpression lambda) return lambda.getBody();
        return PsiTreeUtil.getChildOfType(root, TscriptBlock.class);
    }

    /** The variables of one point of the function; null for a point that is never reached. */
    private static final class State extends HashMap<PsiElement, TscriptFlowValue> {
        State() {
        }

        State(Map<PsiElement, TscriptFlowValue> other) {
            super(other);
        }
    }

    /** The states of the jumps out of a loop or switch statement. */
    private static final class Frame {
        final boolean loop;
        @Nullable State breaks;
        @Nullable State continues;

        Frame(boolean loop) {
            this.loop = loop;
        }
    }

    private record Branches(@Nullable State whenTrue, @Nullable State whenFalse) {
    }

    private static final class Analyzer {
        final PsiElement root;
        final Map<TscriptReferenceExpression, TscriptFlowValue> values = new HashMap<>();
        final Deque<Frame> frames = new ArrayDeque<>();
        /** The joined states of the try parts being analyzed (innermost first). */
        final Deque<State[]> tryCollectors = new ArrayDeque<>();
        /** The expression whose type is computed right now and the state it is computed in. */
        @Nullable PsiElement evaluating;
        @Nullable State state;

        Analyzer(PsiElement root) {
            this.root = root;
        }

        Map<TscriptReferenceExpression, TscriptFlowValue> run() {
            PsiElement body = bodyOf(root);
            if (body == null) return Map.of();
            State start = new State();
            if (root instanceof TscriptParametersOwner owner) {
                for (TscriptParameter parameter : owner.getParameters()) start.put(parameter, TscriptFlowValue.ENTRY);
            }
            ACTIVE.get().push(this);
            try {
                exec(body, start);
            }
            finally {
                ACTIVE.get().pop();
            }
            return values;
        }

        // ---------------------------------------------------------------- statements

        @Nullable State exec(@Nullable PsiElement statement, @Nullable State in) {
            if (statement == null || in == null) return in;
            if (tryCollectors.isEmpty()) return execStatement(statement, in);
            collect(in);
            State out = execStatement(statement, in);
            collect(out);
            return out;
        }

        /** Adds a state of the try part of try statements: their catch part may start there. */
        void collect(@Nullable State state) {
            for (State[] collector : tryCollectors) collector[0] = join(collector[0], state);
        }

        @Nullable State execStatement(PsiElement statement, State in) {
            IElementType type = statement.getNode().getElementType();
            if (type == TscriptElementTypes.BLOCK) {
                State state = in;
                for (PsiElement child : statements(statement)) state = exec(child, state);
                return state;
            }
            if (type == TscriptElementTypes.VAR_DECL_STMT) return declare(statement, in);
            if (type == TscriptElementTypes.EXPR_STMT) return evalAll(statement, in);
            if (type == TscriptElementTypes.IF_STMT) {
                Branches branches = condition(first(expressions(statement)), in);
                List<PsiElement> parts = statements(statement);
                State then = exec(parts.isEmpty() ? null : parts.get(0), branches.whenTrue());
                State otherwise = parts.size() > 1 ? exec(parts.get(1), branches.whenFalse()) : branches.whenFalse();
                return join(then, otherwise);
            }
            if (type == TscriptElementTypes.WHILE_STMT) return whileLoop(statement, in);
            if (type == TscriptElementTypes.DO_WHILE_STMT) return doWhileLoop(statement, in);
            if (type == TscriptElementTypes.FOR_STMT) return forLoop(statement, in);
            if (type == TscriptElementTypes.SWITCH_STMT) return switchStatement(statement, in);
            if (type == TscriptElementTypes.TRY_STMT) return tryStatement(statement, in);
            if (type == TscriptElementTypes.RETURN_STMT || type == TscriptElementTypes.THROW_STMT) {
                evalAll(statement, in);
                return null;
            }
            if (type == TscriptElementTypes.BREAK_STMT) {
                Frame frame = frames.peek();
                if (frame != null) frame.breaks = join(frame.breaks, in);
                return null;
            }
            if (type == TscriptElementTypes.CONTINUE_STMT) {
                for (Frame frame : frames) {
                    if (frame.loop) {
                        frame.continues = join(frame.continues, in);
                        break;
                    }
                }
                return null;
            }
            // declarations (nested functions, classes) are analyzed on their own
            return in;
        }

        State declare(PsiElement statement, State in) {
            State state = in;
            for (PsiElement child = statement.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (!(child instanceof TscriptVariable variable) || state == null) continue;
                PsiElement initializer = variable.getInitializer();
                TscriptType type = initializer == null ? TscriptTypeInference.builtin(variable, "Null") : typeIn(initializer, state);
                if (initializer != null) state = eval(initializer, state);
                state = assign(state, variable, TscriptFlowValue.of(type));
            }
            return state;
        }

        State whileLoop(PsiElement statement, State in) {
            PsiElement condition = first(expressions(statement));
            PsiElement body = first(statements(statement));
            State head = in;
            for (int pass = 0; ; pass++) {
                Frame frame = new Frame(true);
                frames.push(frame);
                Branches branches = condition(condition, head);
                State out = exec(body, branches.whenTrue());
                frames.pop();
                State next = join(head, join(out, frame.continues));
                if (next.equals(head)) return join(branches.whenFalse(), frame.breaks);
                head = pass < MAX_LOOP_PASSES ? next : widen(next);
            }
        }

        State doWhileLoop(PsiElement statement, State in) {
            PsiElement body = first(statements(statement));
            PsiElement condition = first(expressions(statement));
            State head = in;
            for (int pass = 0; ; pass++) {
                Frame frame = new Frame(true);
                frames.push(frame);
                State out = exec(body, head);
                frames.pop();
                Branches branches = condition(condition, join(out, frame.continues));
                State next = join(head, branches.whenTrue());
                if (next.equals(head)) return join(branches.whenFalse(), frame.breaks);
                head = pass < MAX_LOOP_PASSES ? next : widen(next);
            }
        }

        State forLoop(PsiElement statement, State in) {
            TscriptVariable loopVariable = PsiTreeUtil.getChildOfType(statement, TscriptVariable.class);
            List<PsiElement> expressions = expressions(statement);
            boolean hasIn = statement.getNode().findChildByType(TscriptTokenTypes.IN) != null;
            PsiElement target = loopVariable;
            PsiElement iterable;
            if (loopVariable != null) iterable = first(expressions);
            else if (hasIn && expressions.size() >= 2) {
                target = expressions.get(0);
                iterable = expressions.get(1);
            }
            else iterable = first(expressions);

            TscriptType element = TscriptType.ANY;
            State state = in;
            if (iterable != null) {
                if (TscriptTypeInference.isBuiltin(typeIn(iterable, state), "Range")) element = TscriptTypeInference.builtin(iterable, "Integer");
                state = eval(iterable, state);
            }
            if (target != null && !(target instanceof TscriptVariable)) state = evalTarget(target, state);
            PsiElement assigned = target instanceof TscriptVariable ? target : trackedTarget(target);
            PsiElement body = first(statements(statement));
            State head = state;
            for (int pass = 0; ; pass++) {
                Frame frame = new Frame(true);
                frames.push(frame);
                State iteration = assigned == null ? head : assign(head, assigned, TscriptFlowValue.of(element));
                State out = exec(body, iteration);
                frames.pop();
                State next = join(head, join(out, frame.continues));
                if (next.equals(head)) return join(head, frame.breaks);
                head = pass < MAX_LOOP_PASSES ? next : widen(next);
            }
        }

        State switchStatement(PsiElement statement, State in) {
            State state = eval(first(expressions(statement)), in);
            PsiElement body = statement.getNode().findChildByType(TscriptElementTypes.SWITCH_BODY) == null ? null
                    : statement.getNode().findChildByType(TscriptElementTypes.SWITCH_BODY).getPsi();
            Frame frame = new Frame(false);
            frames.push(frame);
            State out = null;
            boolean hasDefault = false;
            if (body != null) {
                for (PsiElement clause = body.getFirstChild(); clause != null; clause = clause.getNextSibling()) {
                    IElementType type = clause.getNode().getElementType();
                    if (type == TscriptElementTypes.CASE_CLAUSE) {
                        State matched = eval(first(expressions(clause)), state);
                        out = join(out, exec(first(statements(clause)), matched));
                    }
                    else if (type == TscriptElementTypes.DEFAULT_CLAUSE) {
                        hasDefault = true;
                        out = join(out, exec(first(statements(clause)), state));
                    }
                }
            }
            frames.pop();
            if (!hasDefault) out = join(out, state);
            return join(out, frame.breaks);
        }

        State tryStatement(PsiElement statement, State in) {
            List<PsiElement> parts = statements(statement);
            PsiElement tryPart = parts.isEmpty() ? null : parts.get(0);
            // the exception may come before or after any statement of the try part
            State[] collector = {null};
            tryCollectors.push(collector);
            State tryOut;
            try {
                tryOut = exec(tryPart, in);
            }
            finally {
                tryCollectors.pop();
            }
            State catchIn = join(join(in, tryOut), collector[0]);
            TscriptVariable exception = PsiTreeUtil.getChildOfType(statement, TscriptVariable.class);
            if (exception != null) catchIn = assign(catchIn, exception, TscriptFlowValue.ANY);
            State catchOut = exec(parts.size() > 1 ? parts.get(1) : null, catchIn);
            return join(tryOut, catchOut);
        }

        // ---------------------------------------------------------------- expressions

        /** Evaluates the expressions of a statement in order. */
        @Nullable State evalAll(PsiElement statement, @Nullable State in) {
            State state = in;
            for (PsiElement expression : expressions(statement)) state = eval(expression, state);
            return state;
        }

        /** Records the reads of the expression and returns the state after its assignments. */
        @Nullable State eval(@Nullable PsiElement expression, @Nullable State in) {
            if (expression == null || in == null) return in;
            IElementType type = expression.getNode().getElementType();
            if (type == TscriptElementTypes.LAMBDA_EXPR) return in; // its body is analyzed on its own
            if (expression instanceof TscriptReferenceExpression ref) {
                PsiElement qualifier = ref.getQualifier();
                if (qualifier != null) return eval(qualifier, in);
                PsiElement target = ref.resolveDeep();
                if (target != null && isTracked(target, root)) {
                    TscriptFlowValue value = in.get(target);
                    if (value != null) values.put(ref, value);
                    else values.remove(ref);
                }
                return in;
            }
            if (type == TscriptElementTypes.ASSIGN_EXPR) {
                List<PsiElement> operands = expressions(expression);
                PsiElement left = first(operands);
                PsiElement right = operands.size() > 1 ? operands.get(1) : null;
                boolean plain = expression.getNode().findChildByType(TscriptTokenTypes.EQ_ASSIGN) != null;
                TscriptType assignedType = plain && right != null ? typeIn(right, in) : TscriptType.ANY;
                State state = eval(right, in);
                PsiElement assigned = trackedTarget(left);
                if (assigned == null) return evalTarget(left, state);
                if (!plain) state = eval(left, state); // 'x += 1' reads x
                return assign(state, assigned, TscriptFlowValue.of(assignedType));
            }
            if (type == TscriptElementTypes.BINARY_EXPR && isLogical(expression)) {
                Branches branches = condition(expression, in);
                return join(branches.whenTrue(), branches.whenFalse());
            }
            return evalChildren(expression, in);
        }

        /** Evaluates the sub expressions in order, also those in argument lists, named arguments, ... */
        @Nullable State evalChildren(PsiElement element, @Nullable State in) {
            State state = in;
            for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
                IElementType type = child.getNode().getElementType();
                if (TscriptElementTypes.EXPRESSIONS.contains(type)) state = eval(child, state);
                else if (child.getFirstChild() != null && !TscriptElementTypes.STATEMENTS.contains(type)) state = evalChildren(child, state);
            }
            return state;
        }

        /** Evaluates the parts of an assignment target that are read ({@code a[i]}, {@code o.x}). */
        @Nullable State evalTarget(@Nullable PsiElement target, @Nullable State in) {
            if (target instanceof TscriptReferenceExpression ref) return ref.getQualifier() == null ? in : eval(ref.getQualifier(), in);
            return eval(target, in);
        }

        /** The states in which the condition is true and false. */
        Branches condition(@Nullable PsiElement expression, @Nullable State in) {
            if (expression == null || in == null) return new Branches(in, in);
            IElementType type = expression.getNode().getElementType();
            if (type == TscriptElementTypes.PAREN_EXPR) return condition(first(expressions(expression)), in);
            if (type == TscriptElementTypes.PREFIX_EXPR && expression.getFirstChild() != null
                    && expression.getFirstChild().getNode().getElementType() == TscriptTokenTypes.NOT) {
                Branches inner = condition(first(expressions(expression)), in);
                return new Branches(inner.whenFalse(), inner.whenTrue());
            }
            if (type == TscriptElementTypes.BINARY_EXPR) {
                List<PsiElement> operands = expressions(expression);
                IElementType operator = operatorOf(expression);
                if (operands.size() == 2 && operator == TscriptTokenTypes.AND) {
                    Branches left = condition(operands.get(0), in);
                    Branches right = condition(operands.get(1), left.whenTrue());
                    return new Branches(right.whenTrue(), join(left.whenFalse(), right.whenFalse()));
                }
                if (operands.size() == 2 && operator == TscriptTokenTypes.OR) {
                    Branches left = condition(operands.get(0), in);
                    Branches right = condition(operands.get(1), left.whenFalse());
                    return new Branches(join(left.whenTrue(), right.whenTrue()), right.whenFalse());
                }
                State state = eval(expression, in);
                Check check = typeCheck(expression, operands, operator);
                if (check == null) return new Branches(state, state);
                return new Branches(narrow(state, check.variable(), check.filter()), narrow(state, check.variable(), check.filter().negate()));
            }
            State state = eval(expression, in);
            return new Branches(state, state);
        }

        private record Check(PsiElement variable, TscriptTypeFilter filter) {
        }

        /** The type check the comparison makes on a variable of the function, or null. */
        @Nullable Check typeCheck(PsiElement expression, List<PsiElement> operands, @Nullable IElementType operator) {
            if (operands.size() != 2 || operator == null) return null;
            PsiElement left = operands.get(0), right = operands.get(1);
            if (operator == TscriptTokenTypes.TYPEOF) {
                PsiElement variable = trackedTarget(left);
                TscriptTypeDeclaration checked = typeReference(right);
                return variable == null || checked == null ? null : new Check(variable, new TscriptTypeFilter(checked, false, true));
            }
            if (operator != TscriptTokenTypes.EQUALS && operator != TscriptTokenTypes.NOT_EQUALS) return null;
            boolean positive = operator == TscriptTokenTypes.EQUALS;
            for (int i = 0; i < 2; i++) {
                PsiElement one = i == 0 ? left : right, other = i == 0 ? right : left;
                // x == null
                PsiElement variable = trackedTarget(one);
                if (variable != null && isNullLiteral(other)) {
                    TscriptTypeDeclaration nullType = TscriptTypeInference.builtin(expression, "Null").single();
                    return nullType == null ? null : new Check(variable, new TscriptTypeFilter(nullType, true, positive));
                }
                // Type(x) == T, typeof x == T
                variable = typeOfVariable(one);
                TscriptTypeDeclaration checked = typeReference(other);
                if (variable != null && checked != null) return new Check(variable, new TscriptTypeFilter(checked, true, positive));
            }
            return null;
        }

        /** The variable x of {@code Type(x)} or {@code typeof x} (a parameter or local variable), or null. */
        @Nullable PsiElement typeOfVariable(PsiElement expression) {
            if (expression instanceof TscriptCallExpression call && call.getCallee() instanceof TscriptReferenceExpression callee
                    && callee.resolveDeep() instanceof TscriptClassDeclaration cls && "Type".equals(cls.getName())
                    && TscriptTypeInference.isBuiltin(cls)) {
                List<PsiElement> arguments = call.getArgumentList() == null ? List.of() : call.getArgumentList().getArguments();
                return arguments.size() == 1 ? trackedTarget(arguments.get(0)) : null;
            }
            if (TscriptPsiUtil.isOfType(expression, TscriptElementTypes.PREFIX_EXPR) && expression.getFirstChild() != null
                    && expression.getFirstChild().getNode().getElementType() == TscriptTokenTypes.TYPEOF) {
                return trackedTarget(first(expressions(expression)));
            }
            if (TscriptPsiUtil.isOfType(expression, TscriptElementTypes.PAREN_EXPR)) return typeOfVariable(first(expressions(expression)));
            return null;
        }

        /** The parameter or local variable the expression is a plain read of, or null. */
        @Nullable PsiElement trackedTarget(@Nullable PsiElement expression) {
            if (expression != null && TscriptPsiUtil.isOfType(expression, TscriptElementTypes.PAREN_EXPR)) {
                return trackedTarget(first(expressions(expression)));
            }
            if (!(expression instanceof TscriptReferenceExpression ref) || ref.getQualifier() != null) return null;
            PsiElement target = ref.resolveDeep();
            return target != null && isTracked(target, root) ? target : null;
        }

        /** The type the expression names ({@code Integer}, {@code geometry.Shape}), or null. */
        static @Nullable TscriptTypeDeclaration typeReference(PsiElement expression) {
            if (!(expression instanceof TscriptReferenceExpression ref)) return null;
            PsiElement target = ref.resolveDeep();
            return target instanceof TscriptTypeDeclaration type && !(target instanceof TscriptNamespaceDeclaration) ? type : null;
        }

        static boolean isNullLiteral(PsiElement expression) {
            return TscriptPsiUtil.isOfType(expression, TscriptElementTypes.LITERAL_EXPR) && expression.getFirstChild() != null
                    && expression.getFirstChild().getNode().getElementType() == TscriptTokenTypes.NULL;
        }

        static boolean isLogical(PsiElement expression) {
            IElementType operator = operatorOf(expression);
            return operator == TscriptTokenTypes.AND || operator == TscriptTokenTypes.OR;
        }

        static @Nullable IElementType operatorOf(PsiElement expression) {
            for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
                IElementType type = child.getNode().getElementType();
                if (TscriptTokenTypes.OPERATORS.contains(type) || type == TscriptTokenTypes.AND || type == TscriptTokenTypes.OR
                        || type == TscriptTokenTypes.XOR || type == TscriptTokenTypes.TYPEOF) return type;
            }
            return null;
        }

        /** The type of the expression in the given state. */
        TscriptType typeIn(PsiElement expression, State state) {
            PsiElement previousExpression = evaluating;
            State previousState = this.state;
            evaluating = expression;
            this.state = state;
            try {
                return TscriptTypeInference.typeOf(expression);
            }
            finally {
                evaluating = previousExpression;
                this.state = previousState;
            }
        }

        // ---------------------------------------------------------------- states

        static @Nullable State assign(@Nullable State in, PsiElement variable, TscriptFlowValue value) {
            if (in == null) return null;
            State state = new State(in);
            state.put(variable, value);
            return state;
        }

        static @Nullable State narrow(@Nullable State in, PsiElement variable, TscriptTypeFilter filter) {
            if (in == null || !in.containsKey(variable)) return in;
            return assign(in, variable, in.get(variable).narrow(filter));
        }

        static @Nullable State join(@Nullable State a, @Nullable State b) {
            if (a == null) return b == null ? null : new State(b);
            if (b == null) return new State(a);
            State result = new State(a);
            for (Map.Entry<PsiElement, TscriptFlowValue> entry : b.entrySet()) {
                result.merge(entry.getKey(), entry.getValue(), TscriptFlowValue::join);
            }
            return result;
        }

        /** Gives up on the types of a loop that do not settle: every variable may be anything. */
        static State widen(State in) {
            State result = new State();
            for (Map.Entry<PsiElement, TscriptFlowValue> entry : in.entrySet()) {
                result.put(entry.getKey(), entry.getValue().join(TscriptFlowValue.ANY));
            }
            return result;
        }

        static @Nullable PsiElement first(List<PsiElement> elements) {
            return elements.isEmpty() ? null : elements.get(0);
        }

        static List<PsiElement> expressions(PsiElement element) {
            return TscriptTypeInference.expressions(element);
        }

        static List<PsiElement> statements(PsiElement element) {
            List<PsiElement> result = new ArrayList<>();
            for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (TscriptElementTypes.STATEMENTS.contains(child.getNode().getElementType())) result.add(child);
            }
            return result;
        }
    }
}
