package com.tscript.compiler.impl.analyze;

import com.tscript.compiler.source.tree.*;
import com.tscript.compiler.impl.utils.Errors;
import com.tscript.compiler.source.utils.TreeScanner;

import java.util.Set;

public class PostSyntaxChecker {

    /** The operator functions with the number of their parameters. */
    public static final java.util.Map<String, Integer> OPERATOR_FUNCTIONS = java.util.Map.of(
            "__str__", 0
    );

    public static void check(Tree tree){
        tree.accept(new Checker());
    }


    private static class Checker extends TreeScanner<Void, Void> {

        boolean isConstant = false;

        /** Whether the innermost enclosing class is a native class. */
        boolean inNativeClass = false;

        @Override
        public Void visitFunction(FunctionTree node, Void unused) {
            scan(node.getParameters(), null);

            Set<Modifier> modifiers = node.getModifiers().getFlags();

            if (modifiers.contains(Modifier.ABSTRACT) && modifiers.contains(Modifier.STATIC)) {
                throw Errors.canNotUseStaticOnAbstract(node.getLocation());
            }

            if (modifiers.contains(Modifier.ABSTRACT) && modifiers.contains(Modifier.PRIVATE)) {
                throw Errors.canNotUsePrivateOnAbstract(node.getLocation());
            }

            if (modifiers.contains(Modifier.OPERATOR)) {
                if (modifiers.contains(Modifier.STATIC))
                    throw Errors.operatorFunctionCanNotBeStatic(node.getLocation());
                Integer parameterCount = OPERATOR_FUNCTIONS.get(node.getName());
                if (parameterCount == null)
                    throw Errors.unknownOperatorFunction(node.getName(), OPERATOR_FUNCTIONS.keySet(), node.getLocation());
                // abstract functions are declared without parameter list
                if (!modifiers.contains(Modifier.ABSTRACT) && node.getParameters().size() != parameterCount)
                    throw Errors.invalidOperatorSignature(node.getName(), parameterCount, node.getLocation());
            }

            if (node.getBody() != null)
                scan(node.getBody(), null);

            return null;
        }


        @Override
        public Void visitClass(ClassTree node, Void unused) {
            boolean isNative = node.getModifiers().getFlags().contains(Modifier.NATIVE);
            if (isNative && node.getSuper() != null && !node.getSuper().isEmpty())
                throw Errors.nativeClassCanNotExtend(node.getLocation());
            boolean outer = inNativeClass;
            inNativeClass = isNative;
            try {
                return super.visitClass(node, unused);
            }
            finally {
                inNativeClass = outer;
            }
        }

        @Override
        public Void visitNamespace(NamespaceTree node, Void unused) {
            boolean outer = inNativeClass;
            inNativeClass = false;
            try {
                return super.visitNamespace(node, unused);
            }
            finally {
                inNativeClass = outer;
            }
        }

        @Override
        public Void visitConstructor(ConstructorTree node, Void unused) {
            boolean isNative = node.getModifiers().getFlags().contains(Modifier.NATIVE);
            if (isNative && !inNativeClass)
                throw Errors.nativeConstructorOutsideOfNativeClass(node.getLocation());
            if (!isNative && inNativeClass
                    && node instanceof com.tscript.compiler.impl.utils.TCTree.TCConstructorTree tc
                    && !tc.explicitSuperCall)
                throw Errors.nativeClassConstructorMustCallSuper(node.getLocation());
            return super.visitConstructor(node, unused);
        }

        @Override
        public Void visitVarDefs(VarDefsTree node, Void unused) {
            if (node.getModifiers().getFlags().contains(Modifier.NATIVE)) {
                if (!inNativeClass)
                    throw Errors.nativeFieldOutsideOfNativeClass(node.getLocation());
                for (VarDefTree def : node.getDefinitions()) {
                    if (def.getInitializer() != null)
                        throw Errors.nativeFieldCanNotBeInitialized(def.getLocation());
                }
                return null;
            }
            boolean isConstant = this.isConstant;
            this.isConstant = node.getModifiers().getFlags().contains(Modifier.CONSTANT);
            scan(node.getDefinitions(), null);
            this.isConstant = isConstant;
            return null;
        }

        @Override
        public Void visitLambda(LambdaTree node, Void unused) {
            boolean outer = inNativeClass;
            inNativeClass = false;
            try {
                return super.visitLambda(node, unused);
            }
            finally {
                inNativeClass = outer;
            }
        }

        @Override
        public Void visitVarDef(VarDefTree node, Void unused) {
            if (node.getInitializer() == null && isConstant){
                throw Errors.constantMustBeInitialized(node.getLocation());
            }
            return super.visitVarDef(node, unused);
        }

        @Override
        public Void visitExpressionStatement(ExpressionStatementTree node, Void unused) {
            // an assignment is a statement (as in the reference implementation): it is only
            // allowed as a whole expression statement, never as a part of another expression
            if (node.getExpression() instanceof AssignTree assign) {
                checkAssignTarget(assign);
                return super.visitAssign(assign, unused);
            }
            return super.visitExpressionStatement(node, unused);
        }

        @Override
        public Void visitAssign(AssignTree node, Void unused) {
            // reached for assignments within other expressions only, e.g. x = y = 1;
            throw Errors.assignmentIsNotAnExpression(node.getLocation());
        }

        private void checkAssignTarget(AssignTree node) {
            if (node.getLeftOperand() instanceof CallTree){
                throw Errors.canNotAssignToCallResult(node.getLocation());
            }
            ExpressionTree target = node.getLeftOperand();
            if (!(target instanceof VariableTree || target instanceof MemberAccessTree
                    || target instanceof ContainerAccessTree || target instanceof SuperTree)){
                throw Errors.invalidAssignmentTarget(node.getLocation());
            }
        }
    }

}
