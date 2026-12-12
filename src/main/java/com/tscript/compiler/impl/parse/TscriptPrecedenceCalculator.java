package com.tscript.compiler.impl.parse;

import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.impl.utils.TreeMaker;
import com.tscript.compiler.source.tree.ExpressionTree;
import com.tscript.compiler.source.tree.Operation;

import java.util.HashMap;

public final class TscriptPrecedenceCalculator {

    private static final HashMap<Object, Integer> precedences = new HashMap<>();

    /*
     * The precedences follow the reference implementation (a higher value binds stronger):
     *   ^                              (unary + and - bind weaker than ^, e.g. -2^2 == -4)
     *   * / // %
     *   + -
     *   << >> >>>                      (not part of the reference implementation)
     *   :                              (ranges: a+1:b-1 == (a+1):(b-1))
     *   == != < <= > >= typeof         (not binds weaker than the comparisons: not a == b == not (a == b))
     *   and
     *   or xor
     *   = += -= ...                    (right associative)
     */
    public static final int POW = 100;
    public static final int MULTIPLICATIVE = 90;
    public static final int ADDITIVE = 80;
    public static final int SHIFT = 70;
    public static final int RANGE = 60;
    public static final int COMPARISON = 50;
    public static final int AND = 40;
    public static final int OR = 30;
    public static final int ASSIGNMENT = 0;

    static {
        precedences.put(TscriptTokenType.POW, POW);
        precedences.put(TscriptTokenType.MUL, MULTIPLICATIVE);
        precedences.put(TscriptTokenType.IDIV, MULTIPLICATIVE);
        precedences.put(TscriptTokenType.DIV, MULTIPLICATIVE);
        precedences.put(TscriptTokenType.MOD, MULTIPLICATIVE);
        precedences.put(TscriptTokenType.PLUS, ADDITIVE);
        precedences.put(TscriptTokenType.MINUS, ADDITIVE);
        precedences.put(TscriptTokenType.SHIFT_AL, SHIFT);
        precedences.put(TscriptTokenType.SHIFT_AR, SHIFT);
        precedences.put(TscriptTokenType.SHIFT_LR, SHIFT);
        precedences.put(TscriptTokenType.COLON, RANGE);
        precedences.put(TscriptTokenType.GREATER, COMPARISON);
        precedences.put(TscriptTokenType.LESS, COMPARISON);
        precedences.put(TscriptTokenType.GREATER_EQ, COMPARISON);
        precedences.put(TscriptTokenType.LESS_EQ, COMPARISON);
        precedences.put(TscriptTokenType.TYPEOF, COMPARISON);
        precedences.put(TscriptTokenType.EQUALS, COMPARISON);
        precedences.put(TscriptTokenType.NOT_EQUALS, COMPARISON);
        precedences.put(TscriptTokenType.AND, AND);
        precedences.put(TscriptTokenType.XOR, OR);
        precedences.put(TscriptTokenType.OR, OR);
        precedences.put(TscriptTokenType.EQ_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.ADD_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.SUB_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.MUL_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.DIV_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.IDIV_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.MOD_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.POW_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.SHIFT_AL_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.SHIFT_AR_ASSIGN, ASSIGNMENT);
        precedences.put(TscriptTokenType.SHIFT_LR_ASSIGN, ASSIGNMENT);
    }

    private TscriptPrecedenceCalculator(){
    }

    public static int calculate(Token<TscriptTokenType> token){
        if (!isBinaryOperator(token))
            throw new IllegalStateException(token.getTag() + " is not a binary expression");
        return precedences.get(token.getTag());
    }

    public static boolean isBinaryOperator(Token<TscriptTokenType> type){
        return precedences.containsKey(type.getTag());
    }

    public static boolean isRightAssociative(Token<TscriptTokenType> type){
        return precedences.get(type.getTag()) == ASSIGNMENT;
    }

    public static TCTree.TCExpressionTree apply(TreeMaker factory, Token<TscriptTokenType> op, TCTree.TCExpressionTree lhs, TCTree.TCExpressionTree rhs) {
        TscriptTokenType tag = op.getTag();
        if (tag == TscriptTokenType.SHIFT_LR || tag == TscriptTokenType.SHIFT_LR_ASSIGN) {
            // lexed, but there is no unsigned shift in the language (yet)
            throw new com.tscript.compiler.source.utils.CompileException("the operator '" + tag.name
                    + "' is not supported: use '>>' and a bit mask, e.g. (x >> n) and 0x7FFFFFFF for n = 1",
                    op.getLocation(), com.tscript.compiler.impl.utils.Phase.PARSING);
        }
        return switch (tag) {

            case EQ_ASSIGN -> factory.AssignTree(op.getLocation(), lhs, rhs);

            case ADD_ASSIGN, SUB_ASSIGN,
                    MUL_ASSIGN, DIV_ASSIGN,
                    IDIV_ASSIGN, MOD_ASSIGN,
                    POW_ASSIGN, SHIFT_LR_ASSIGN,
                    SHIFT_AL_ASSIGN, SHIFT_AR_ASSIGN
                    -> factory.AssignTree(
                            op.getLocation(),
                            lhs,
                            factory.BinaryOperationTree(op.getLocation(), lhs, rhs, Operation.withoutAssign(tag.name)));

            case PLUS, MINUS, MUL, DIV,
                    IDIV, MOD, POW, SHIFT_AL,
                    SHIFT_AR , SHIFT_LR, AND, OR,
                    XOR, GREATER, LESS, GREATER_EQ, NOT_EQUALS,
                    EQUALS, LESS_EQ -> factory.BinaryOperationTree(op.getLocation(), lhs, rhs, Operation.of(tag.name));

            case TYPEOF -> factory.IsTypeofTree(op.getLocation(), lhs, rhs);

            case COLON -> factory.RangeTree(op.getLocation(), lhs, rhs);

            default -> throw new IllegalStateException(tag + " is not a binary expression");
        };
    }

}
