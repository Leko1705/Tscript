package com.tscript.runtime.typing;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;
import com.tscript.runtime.tni.TNIUtils;

import java.util.*;
import java.util.regex.Pattern;


public class TString extends PrimitiveObject<String>
        implements ContainerAccessibleObject, IterableObject{

    private static final Prelude.Ref SIZE_DECL = Prelude.ref("String.size");
    private static final Prelude.Ref FIND_DECL = Prelude.ref("String.find");
    private static final Prelude.Ref SPLIT_DECL = Prelude.ref("String.split");
    private static final Prelude.Ref TO_UPPER_CASE_DECL = Prelude.ref("String.toUpperCase");
    private static final Prelude.Ref TO_LOWER_CASE_DECL = Prelude.ref("String.toLowerCase");
    private static final Prelude.Ref REPLACE_DECL = Prelude.ref("String.replace");
    private static final Prelude.Ref FROM_UNICODE_DECL = Prelude.ref("String.fromUnicode");
    private static final Prelude.Ref JOIN_DECL = Prelude.ref("String.join");

    public static final TString EMPTY = new TString("");

    public static final Type TYPE =
            Type.newBuilder("String")
                    .addMember(Member.of(Visibility.PUBLIC, false, "fromUnicode", new FromUnicodeStaticMethod()))
                    .addMember(Member.of(Visibility.PUBLIC, false, "join", new JoinStaticMethod()))
                    .setConstructor((env, args) -> {
                        String repr = TNIUtils.toString(env, args.get(0));
                        if (repr == null) return null;
                        return new TString(repr);
                    })
                    .build();

    public static final Type ITR_TYPE = Type.newBuilder("StringIterator")
            .setConstructor((env, args) -> { throw new AssertionError(); })
            .setAbstract(true)
            .build();

    private final Map<String, Member> methods = new HashMap<>(Map.of(
            "size", Member.of(Visibility.PUBLIC, false, "size", new SizeMethod()),
            "find", Member.of(Visibility.PUBLIC, false, "find", new FindMethod()),
            "split", Member.of(Visibility.PUBLIC, false, "split", new SplitMethod()),
            "toUpperCase", Member.of(Visibility.PUBLIC, false, "toUpperCase", new ToUpperCaseMethod()),
            "toLowerCase", Member.of(Visibility.PUBLIC, false, "toLowerCase", new ToLowerCaseMethod()),
            "replace", Member.of(Visibility.PUBLIC, false, "replace", new ReplaceMethod())
    ));

    @JITSensitive
    public TString(String value) {
        super(value);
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

    @Override
    public TObject readFromContainer(TThread thread, TObject key) {
        if (!(key instanceof TInteger || key instanceof Range)){
            thread.reportRuntimeError("invalid key " + key.getType() + ": <Integer> or <Range> expected");
            return null;
        }
        String content = getValue();
        if (key instanceof TInteger i) {
            int index = i.getValue();
            if (index < 0 || index >= content.length()) {
                thread.reportRuntimeError("index " + index + " out of bounds for length " + content.length());
                return null;
            }
            return new TString(Character.toString(content.charAt(index)));
        }
        else {
            // the range is clipped to the string, as in the reference implementation
            Range range = (Range) key;
            int from = Math.max(0, Math.min(range.getFrom(), content.length()));
            int to = Math.max(from, Math.min(range.getTo(), content.length()));
            return new TString(content.substring(from, to));
        }
    }

    @Override
    public IteratorObject iterator() {
        return new TStringIterator();
    }

    private class TStringIterator implements IteratorObject {

        int i = 0;
        int len = TString.this.getValue().length();

        @Override
        public boolean hasNext() {
            return i < len;
        }

        @Override
        public TObject next() {
            char c = TString.this.getValue().charAt(i++);
            return new TString(Character.toString(c));
        }

        @Override
        public Type getType() {
            return ITR_TYPE;
        }

        @Override
        public Iterable<Member> getMembers() {
            return List.of();
        }
    }


    private class SizeMethod extends NativeFunction {

        SizeMethod() {
            super(SIZE_DECL);
        }

        @Override
        public String getName() {
            return "size";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return new TInteger(getValue().length());
        }
    }

    private class FindMethod extends NativeFunction {

        FindMethod() {
            super(FIND_DECL);
        }

        @Override
        public String getName() {
            return "find";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (!(arguments.get(0) instanceof TString str)) {
                env.reportRuntimeError("required: String; got:" + arguments.get(0).getType());
                return null;
            }

            if (!(arguments.get(1) instanceof TInteger start)) {
                env.reportRuntimeError("required: Integer; got:" + arguments.get(1).getType());
                return null;
            }

            if (!(arguments.get(2) instanceof TBoolean backwards)) {
                env.reportRuntimeError("required: Boolean; got:" + arguments.get(2).getType());
                return null;
            }

            // the position of the search term, or null if it is not found (as in the reference implementation)
            int index = backwards.getValue()
                    ? getValue().lastIndexOf(str.getValue(), start.getValue())
                    : getValue().indexOf(str.getValue(), start.getValue());
            return index == -1 ? Null.INSTANCE : new TInteger(index);
        }
    }


    private class SplitMethod extends NativeFunction {

        SplitMethod() {
            super(SPLIT_DECL);
        }

        @Override
        public String getName() {
            return "split";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (!(arguments.get(0) instanceof TString separator)) {
                env.reportRuntimeError("required: String; got:" + arguments.get(0).getType());
                return null;
            }

            String[] split = getValue().split(Pattern.quote(separator.getValue()));
            List<TObject> arr = new ArrayList<>(split.length);
            for (String str : split) arr.add(new TString(str));
            return new TArray(arr);
        }

    }


    private class ToUpperCaseMethod extends NativeFunction {

        ToUpperCaseMethod() {
            super(TO_UPPER_CASE_DECL);
        }

        @Override
        public String getName() {
            return "toUpperCase";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return new TString(getValue().toUpperCase());
        }
    }


    private class ToLowerCaseMethod extends NativeFunction {

        ToLowerCaseMethod() {
            super(TO_LOWER_CASE_DECL);
        }

        @Override
        public String getName() {
            return "toLowerCase";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            return new TString(getValue().toLowerCase());
        }
    }


    private class ReplaceMethod extends NativeFunction {

        ReplaceMethod() {
            super(REPLACE_DECL);
        }

        @Override
        public String getName() {
            return "replace";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (!(arguments.get(0) instanceof TString pattern)) {
                env.reportRuntimeError("required: String; got:" + arguments.get(0).getType());
                return null;
            }

            if (!(arguments.get(1) instanceof TString replacement)) {
                env.reportRuntimeError("required: replacement; got:" + arguments.get(1).getType());
                return null;
            }

            return new TString(getValue().replace(pattern.getValue(), replacement.getValue()));
        }

    }


    private static class FromUnicodeStaticMethod extends NativeFunction {

        FromUnicodeStaticMethod() {
            super(FROM_UNICODE_DECL);
        }

        @Override
        public String getName() {
            return "fromUnicode";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            StringBuilder buf = new StringBuilder();

            // a single character code or an array of character codes
            if (arguments.get(0) instanceof TInteger code) {
                return new TString(Character.toString((char) code.getValue().intValue()));
            }

            if (!(arguments.get(0) instanceof TArray characters)) {
                env.reportRuntimeError("required: Integer or Array of Integers; got: " + arguments.get(0).getType().getName());
                return null;
            }

            for (TObject obj : characters.getValue()){
                if (!(obj instanceof TInteger unicode)) {
                    env.reportRuntimeError("array contents bust be type of Integer");
                    return null;
                }
                buf.append((char) unicode.getValue().intValue());
            }

            return new TString(buf.toString());
        }
    }


    private static class JoinStaticMethod extends NativeFunction {

        JoinStaticMethod() {
            super(JOIN_DECL);
        }

        private static final TString EMPTY = new TString("");

        @Override
        public String getName() {
            return "join";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (!(arguments.get(0) instanceof TArray array)) {
                env.reportRuntimeError("required: Array; got:" + arguments.get(0).getType());
                return null;
            }

            if (!(arguments.get(1) instanceof TString separator)) {
                env.reportRuntimeError("required: String; got:" + arguments.get(1).getType());
                return null;
            }

            StringJoiner joiner = new StringJoiner(separator.getValue());
            // the items are converted to strings (as in the reference implementation)
            for (TObject val : array.getValue()){
                String item = com.tscript.runtime.tni.TNIUtils.toString(env, val);
                if (item == null) return null;
                joiner.add(item);
            }

            return new TString(joiner.toString());
        }
    }


}
