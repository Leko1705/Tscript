package com.tscript.compiler.impl.generation.gen;

import com.tscript.compiler.impl.utils.Phase;
import com.tscript.compiler.source.tree.*;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;
import com.tscript.runtime.core.ALU;
import com.tscript.runtime.core.Opcode;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;

/**
 * Evaluates constant expressions at compile time, e.g. default values of parameters like
 * {@code b = 3 + 3} or {@code c = -1}. As in the reference implementation, default values
 * must be constant: literals and operators applied to constants (with the semantics of
 * the runtime).
 */
final class ConstantFolder {

    private ConstantFolder() {
    }

    /**
     * @return the value of the constant expression
     * @throws CompileException if the expression is not constant
     */
    static TObject evaluate(ExpressionTree expression) {
        TObject value = fold(expression);
        if (value == null)
            throw new CompileException("default values must be constant expressions (literals and operators)",
                    location(expression), Phase.GENERATION);
        return value;
    }

    private static Location location(ExpressionTree expression) {
        return expression instanceof com.tscript.compiler.impl.utils.TCTree tree ? tree.getLocation() : Location.emptyLocation();
    }

    /** @return the value or null if the expression is not constant */
    private static TObject fold(ExpressionTree expression) {
        if (expression instanceof IntegerTree i) return new TInteger(i.get());
        if (expression instanceof FloatTree f) return new TReal(f.get());
        if (expression instanceof StringTree s) return new TString(s.get());
        if (expression instanceof BooleanTree b) return TBoolean.of(b.get());
        if (expression instanceof NullTree) return Null.INSTANCE;
        if (expression instanceof SignTree sign) {
            TObject operand = fold(sign.getOperand());
            if (operand == null) return null;
            return ALU.performUnaryOperation(operand, sign.isNegation() ? Opcode.NEG : Opcode.POS);
        }
        if (expression instanceof NotTree not) {
            TObject operand = fold(not.getOperand());
            if (operand == null) return null;
            return ALU.performUnaryOperation(operand, Opcode.NOT);
        }
        if (expression instanceof BinaryOperationTree binary) {
            TObject left = fold(binary.getLeftOperand());
            TObject right = fold(binary.getRightOperand());
            if (left == null || right == null) return null;
            Operation operation = binary.getOperationType();
            if (operation == Operation.EQUALS) return TBoolean.of(TNIUtils.areEqual(left, right));
            if (operation == Operation.NOT_EQUALS) return TBoolean.of(!TNIUtils.areEqual(left, right));
            try {
                return ALU.performBinaryOperation(left, right, opcode(operation), null);
            }
            catch (ALU.ArithmeticFault e) {
                throw new CompileException(e.getMessage(), location(expression), Phase.GENERATION);
            }
        }
        return null;
    }

    private static Opcode opcode(Operation operation) {
        return switch (operation) {
            case ADD -> Opcode.ADD;
            case SUB -> Opcode.SUB;
            case MUL -> Opcode.MUL;
            case DIV -> Opcode.DIV;
            case MOD -> Opcode.MOD;
            case AND -> Opcode.AND;
            case OR -> Opcode.OR;
            case XOR -> Opcode.XOR;
            case IDIV -> Opcode.IDIV;
            case POW -> Opcode.POW;
            case SHIFT_AL -> Opcode.SHL;
            case SHIFT_AR -> Opcode.SHR;
            case SHIFT_LR -> Opcode.USHR;
            case LESS -> Opcode.LT;
            case GREATER -> Opcode.GT;
            case LESS_EQ -> Opcode.LEQ;
            case GREATER_EQ -> Opcode.GEQ;
            case EQUALS -> Opcode.EQUALS;
            case NOT_EQUALS -> Opcode.NOT_EQUALS;
        };
    }
}
