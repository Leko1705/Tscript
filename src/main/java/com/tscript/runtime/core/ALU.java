package com.tscript.runtime.core;


import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.TNIUtils;
import com.tscript.runtime.typing.*;

import java.util.HashMap;

@SuppressWarnings({"unchecked", "rawtypes"})
public class ALU {

    private static final HashMap<Opcode, HashMap<Class<? extends TObject>, HashMap<Class<? extends TObject>, Operation>>> operationTable = new HashMap<>();

    private static <L extends TObject, R extends TObject> void addOperation(Opcode opcode, Class<L> first, Class<R> second, Operation<L, R> operation){
        HashMap<Class<? extends TObject>, HashMap<Class<? extends TObject>, Operation>> operationAssociations;

        if (operationTable.containsKey(opcode)){
            operationAssociations = operationTable.get(opcode);
        }
        else {
            operationAssociations = new HashMap<>();
            operationTable.put(opcode, operationAssociations);
        }

        if (operationAssociations.containsKey(first)){
            HashMap<Class<? extends TObject>, Operation> operationsPerType = operationAssociations.get(first);
            operationsPerType.put(second, operation);
        }
        else {
            HashMap<Class<? extends TObject>, Operation> operationsPerType = new HashMap<>();
            operationsPerType.put(second, operation);
            operationAssociations.put(first, operationsPerType);
        }

    }


    static {
        init();
    }

    private static void init(){
        addOperation(Opcode.ADD, TInteger.class, TInteger.class, (i1, i2) -> new TInteger(i1.getValue() + i2.getValue()));
        addOperation(Opcode.ADD, TInteger.class, TReal.class, (i1, i2) -> new TReal(i1.getValue() + i2.getValue()));
        addOperation(Opcode.ADD, TReal.class, TInteger.class, (i1, i2) -> new TReal(i1.getValue() + i2.getValue()));
        addOperation(Opcode.ADD, TReal.class, TReal.class, (i1, i2) -> new TReal(i1.getValue() + i2.getValue()));

        addOperation(Opcode.SUB, TInteger.class, TInteger.class, (i1, i2) ->new TInteger(i1.getValue() - i2.getValue()));
        addOperation(Opcode.SUB, TInteger.class, TReal.class, (i1, i2) ->new TReal(i1.getValue() - i2.getValue()));
        addOperation(Opcode.SUB, TReal.class, TInteger.class, (i1, i2) ->new TReal(i1.getValue() - i2.getValue()));
        addOperation(Opcode.SUB, TReal.class, TReal.class, (i1, i2) ->new TReal(i1.getValue() - i2.getValue()));

        addOperation(Opcode.MUL, TInteger.class, TInteger.class, (i1, i2) -> new TInteger(i1.getValue() * i2.getValue()));
        addOperation(Opcode.MUL, TReal.class, TInteger.class, (i1, i2) -> new TReal(i1.getValue() * i2.getValue()));
        addOperation(Opcode.MUL, TInteger.class, TReal.class, (i1, i2) -> new TReal(i1.getValue() * i2.getValue()));
        addOperation(Opcode.MUL, TReal.class, TReal.class, (i1, i2) -> new TReal(i1.getValue() * i2.getValue()));

        addOperation(Opcode.DIV, TInteger.class, TInteger.class, (i1, i2) -> new TReal((double) i1.getValue() / i2.getValue()));
        addOperation(Opcode.DIV, TReal.class, TInteger.class, (i1, i2) -> new TReal((double) i1.getValue() / i2.getValue()));
        addOperation(Opcode.DIV, TInteger.class, TReal.class, (i1, i2) -> new TReal((double) i1.getValue() / i2.getValue()));
        addOperation(Opcode.DIV, TReal.class, TReal.class, (i1, i2) -> new TReal((double) i1.getValue() / i2.getValue()));

        // // and % as in the reference implementation: the remainder is never negative
        // (0 <= a % b < |b|) and a // b == (a - a % b) / b
        addOperation(Opcode.IDIV, TInteger.class, TInteger.class, (i1, i2) -> new TInteger(intDiv(i1.getValue(), i2.getValue())));
        addOperation(Opcode.IDIV, TInteger.class, TReal.class, (i1, i2) -> new TReal(realDiv(i1.getValue(), i2.getValue())));
        addOperation(Opcode.IDIV, TReal.class, TInteger.class, (i1, i2) -> new TReal(realDiv(i1.getValue(), i2.getValue())));
        addOperation(Opcode.IDIV, TReal.class, TReal.class, (i1, i2) -> new TReal(realDiv(i1.getValue(), i2.getValue())));
        addOperation(Opcode.MOD, TInteger.class, TInteger.class, (i1, i2) -> new TInteger(intMod(i1.getValue(), i2.getValue())));
        addOperation(Opcode.MOD, TInteger.class, TReal.class, (i1, i2) -> new TReal(realMod(i1.getValue(), i2.getValue())));
        addOperation(Opcode.MOD, TReal.class, TInteger.class, (i1, i2) -> new TReal(realMod(i1.getValue(), i2.getValue())));
        addOperation(Opcode.MOD, TReal.class, TReal.class, (i1, i2) -> new TReal(realMod(i1.getValue(), i2.getValue())));

        // Integer ^ Integer is an Integer (with 32 bit overflow) for exponents >= 0, else a Real
        addOperation(Opcode.POW, TInteger.class, TInteger.class, (i1, i2) -> i2.getValue() >= 0
                ? new TInteger(intPow(i1.getValue(), i2.getValue()))
                : new TReal(Math.pow(i1.getValue(), i2.getValue())));
        addOperation(Opcode.POW, TReal.class, TInteger.class, (i1, i2) -> new TReal(Math.pow(i1.getValue(), i2.getValue())));
        addOperation(Opcode.POW, TInteger.class, TReal.class, (i1, i2) -> new TReal(Math.pow(i1.getValue(), i2.getValue())));
        addOperation(Opcode.POW, TReal.class, TReal.class, (i1, i2) -> new TReal(Math.pow(i1.getValue(), i2.getValue())));

        addOperation(Opcode.SHL, TInteger.class, TInteger.class, (i1, i2) -> new TInteger( i1.getValue() << i2.getValue()));
        addOperation(Opcode.SHR, TInteger.class, TInteger.class, (i1, i2) -> new TInteger( i1.getValue() >> i2.getValue()));
        addOperation(Opcode.USHR, TInteger.class, TInteger.class, (i1, i2) -> new TInteger(i1.getValue() >>> i2.getValue()));





        addOperation(Opcode.AND, TInteger.class, TInteger.class, (i1, i2) -> new TInteger( i1.getValue() & i2.getValue()));
        addOperation(Opcode.AND, TBoolean.class, TBoolean.class, (i1, i2) -> TBoolean.of(i1.getValue() && i2.getValue()));

        addOperation(Opcode.OR, TInteger.class, TInteger.class, (i1, i2) -> new TInteger( i1.getValue() | i2.getValue()));
        addOperation(Opcode.OR, TBoolean.class, TBoolean.class, (i1, i2) -> TBoolean.of(i1.getValue() || i2.getValue()));

        addOperation(Opcode.XOR, TInteger.class, TInteger.class, (i1, i2) -> new TInteger( i1.getValue() ^ i2.getValue()));
        addOperation(Opcode.XOR, TBoolean.class, TBoolean.class, (i1, i2) -> TBoolean.of(i1.getValue() ^ i2.getValue()));
    }

    /**
     * Reported by an operation for an error with an own message, e.g. a division by zero.
     */
    public static final class ArithmeticFault extends RuntimeException {
        public ArithmeticFault(String message) {
            super(message, null, false, false);
        }
    }

    public static final String DIVISION_BY_ZERO = "division by zero";

    /** Integer division rounding towards minus infinity (32 bit overflow, as in the reference implementation). */
    public static int intDiv(int a, int b) {
        if (b == 0) throw new ArithmeticFault(DIVISION_BY_ZERO);
        long m = intMod(a, b);
        return (int) ((a - m) / b);
    }

    /** The remainder of the integer division: 0 <= a % b < |b|. */
    public static int intMod(int a, int b) {
        if (b == 0) throw new ArithmeticFault(DIVISION_BY_ZERO);
        return (int) Math.floorMod((long) a, Math.abs((long) b));
    }

    public static double realMod(double a, double b) {
        if (b == 0) throw new ArithmeticFault(DIVISION_BY_ZERO);
        double m = a - b * Math.floor(a / b);
        if (m < 0) m += Math.abs(b);
        return m;
    }

    public static double realDiv(double a, double b) {
        if (b == 0) return a / b;
        double m = a - b * Math.floor(a / b);
        if (m < 0) m += Math.abs(b);
        return Math.rint((a - m) / b);
    }

    /** base ^ exponent for exponent >= 0 with 32 bit overflow (square and multiply). */
    public static int intPow(int base, int exponent) {
        int result = 1;
        int factor = base;
        while (exponent != 0) {
            if ((exponent & 1) != 0) result *= factor;
            factor *= factor;
            exponent >>>= 1;
        }
        return result;
    }

    public static TObject performBinaryOperation(TObject first, TObject second, Opcode operation, Environment env){
        if (operation == Opcode.ADD && (first instanceof TString || second instanceof TString))
            return new TString(TNIUtils.toString(env, first) + TNIUtils.toString(env, second));
        switch (operation) {
            case LT, GT, LEQ, GEQ -> {
                // comparisons with NaN are false
                if ((first instanceof TReal r1 && Double.isNaN(r1.getValue()))
                        || (second instanceof TReal r2 && Double.isNaN(r2.getValue()))) {
                    if ((first instanceof TInteger || first instanceof TReal)
                            && (second instanceof TInteger || second instanceof TReal))
                        return TBoolean.FALSE;
                }
                Integer order = TNIUtils.order(first, second);
                if (order == null) return null;
                return TBoolean.of(switch (operation) {
                    case LT -> order < 0;
                    case GT -> order > 0;
                    case LEQ -> order <= 0;
                    default -> order >= 0;
                });
            }
            default -> {}
        }
        Operation algorithm = getValueOperation(first.getClass(), second.getClass(), operation);
        if (algorithm == null) return null;
        return algorithm.operate(first, second);
    }

    public static TObject performUnaryOperation(TObject object, Opcode operation){
        if (operation == Opcode.NOT)
            return performNotOp(object);
        else if (operation == Opcode.NEG)
            return performNegationOp(object);
        else if (operation == Opcode.POS)
            return checkIsInt(object);
        throw new UnsupportedOperationException(operation.name());
    }

    private static TObject checkIsInt(TObject value) {
        if (!(value instanceof TInteger) && !(value instanceof TReal)){
            return null;
        }
        return value;
    }

    private static TObject performNotOp(TObject object){
        if (object instanceof TBoolean b)
            return TBoolean.of(!b.getValue());
        else if (object instanceof TInteger i)
            return new TInteger(~i.getValue());
        return null;
    }

    private static TObject performNegationOp(TObject object){
        if (object instanceof TInteger i)
            return new TInteger(-i.getValue());
        else if (object instanceof TReal i)
            return new TReal(-i.getValue());
        return null;
    }

    private static Operation getValueOperation(Class<? extends TObject> first, Class<? extends TObject> second, Opcode operation){
        HashMap<Class<? extends TObject>, HashMap<Class<? extends TObject>, Operation>> operationAssociations = operationTable.get(operation);
        if (operationAssociations == null) return null;
        HashMap<Class<? extends TObject>, Operation> opsPerType = operationAssociations.get(first);
        if (opsPerType == null) return null;
        else return opsPerType.get(second);
    }

    private interface Operation<L, R> {
        TObject operate(L left, R right);
    }

}