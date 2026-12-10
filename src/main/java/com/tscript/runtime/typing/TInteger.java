package com.tscript.runtime.typing;


import com.tscript.runtime.jit.JITSensitive;

public class TInteger extends PrimitiveObject<Integer> {

    public static final Type TYPE =
            Type.newBuilder("Integer")
                    .setConstructor(((env, params) -> {
                        TObject value = params.get(0);

                        if (value instanceof TInteger i) {
                            return i;
                        }
                        if (value instanceof TBoolean b){
                            return new TInteger(b.getValue() ? 1 : 0);
                        }
                        // Reals and numbers in strings are rounded down (as in the reference implementation)
                        if (value instanceof TReal real){
                            if (!Double.isFinite(real.getValue())) {
                                env.reportRuntimeError("can not convert " + real.getDisplayName() + " to Integer: the value must be finite");
                                return null;
                            }
                            return new TInteger(NumberConversion.toInt32(Math.floor(real.getValue())));
                        }
                        if (value instanceof TString string){
                            Double parsed = NumberConversion.parseIntegerString(string.getValue());
                            if (parsed == null) {
                                env.reportRuntimeError("can not convert string '" + string.getValue() + "' to Integer");
                                return null;
                            }
                            if (!Double.isFinite(parsed)) {
                                env.reportRuntimeError("can not convert string '" + string.getValue() + "' to Integer: the value must be finite");
                                return null;
                            }
                            return new TInteger(NumberConversion.toInt32(Math.floor(parsed)));
                        }

                        env.reportRuntimeError("can not convert " + value.getDisplayName() + " to Integer");
                        return null;
                    })).build();

    @JITSensitive
    public TInteger(int value) {
        super(value);
    }

    @Override
    public Type getType() {
        return TYPE;
    }
}
