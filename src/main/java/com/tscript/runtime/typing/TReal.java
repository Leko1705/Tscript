package com.tscript.runtime.typing;

import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TReal extends PrimitiveObject<Double> {

    private static final Prelude.Ref IS_FINITE_DECL = Prelude.ref("Real.isFinite");
    private static final Prelude.Ref IS_INFINITE_DECL = Prelude.ref("Real.isInfinite");
    private static final Prelude.Ref IS_NAN_DECL = Prelude.ref("Real.isNan");
    private static final Prelude.Ref NAN_DECL = Prelude.ref("Real.nan");
    private static final Prelude.Ref INF_DECL = Prelude.ref("Real.inf");

    public static final Type TYPE =
            Type.newBuilder("Real")
                    .addMember(Member.of(Visibility.PUBLIC, false, "nan", new GetNanStaticMethod()))
                    .addMember(Member.of(Visibility.PUBLIC, false, "inf", new GetInfiniteStaticMethod()))
                    .setConstructor((env, params) -> {
                        TObject value = params.get(0);

                        if (value instanceof TReal r) {
                            return new TReal(r.getValue());
                        }

                        if (value instanceof TInteger integer){
                            return new TReal(integer.getValue().doubleValue());
                        }

                        if (value instanceof TString string){
                            try {
                                return new TReal(Double.parseDouble(string.getValue()));
                            }
                            catch (NumberFormatException e){
                                env.reportRuntimeError("can not convert string '" + string.getValue() + "' to Real");
                                return null;
                            }
                        }

                        env.reportRuntimeError("can not convert " + value.getDisplayName() + " to Real");
                        return null;
                    }).build();

    private final Map<String, Member> methods;

    @JITSensitive
    public TReal(double value) {
        super(value);
        methods = new HashMap<>(Map.of(
                "isFinite", Member.of(Visibility.PUBLIC, false, "isFinite", new IsFiniteMethod()),
                "isInfinite", Member.of(Visibility.PUBLIC, false, "isInfinite", new IsInfiniteMethod()),
                "isNan", Member.of(Visibility.PUBLIC, false, "isNan", new IsNanMethod())
        ));
    }

    @Override
    public  Type getType() {
        return TYPE;
    }

    @Override
    public Iterable<Member> getMembers() {
        return methods.values();
    }

    @Override
    public Member loadMember(String name) {
        return methods.get(name);
    }

    private class IsFiniteMethod extends NativeFunction {

        IsFiniteMethod() {
            super(IS_FINITE_DECL);
        }

        @Override
        public String getName() {
            return "isFinite";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return TBoolean.of(!getValue().isInfinite());
        }
    }


    private class IsInfiniteMethod extends NativeFunction {

        IsInfiniteMethod() {
            super(IS_INFINITE_DECL);
        }

        @Override
        public String getName() {
            return "isInfinite";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return TBoolean.of(getValue().isInfinite());
        }
    }


    private class IsNanMethod extends NativeFunction {

        IsNanMethod() {
            super(IS_NAN_DECL);
        }

        @Override
        public String getName() {
            return "isNan";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return TBoolean.of(getValue().isNaN());
        }
    }


    private static class GetNanStaticMethod extends NativeFunction {

        GetNanStaticMethod() {
            super(NAN_DECL);
        }

        private static final TReal NAN = new TReal(Double.NaN);

        @Override
        public String getName() {
            return "nan";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return NAN;
        }
    }

    private static class GetInfiniteStaticMethod extends NativeFunction {

        GetInfiniteStaticMethod() {
            super(INF_DECL);
        }

        private static final TReal INF = new TReal(Double.POSITIVE_INFINITY);

        @Override
        public String getName() {
            return "inf";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return INF;
        }
    }
}
