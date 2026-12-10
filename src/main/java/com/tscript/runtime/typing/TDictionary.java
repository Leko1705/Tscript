package com.tscript.runtime.typing;



import com.tscript.runtime.core.TThread;
import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;

import java.util.*;

public class TDictionary extends PrimitiveObject<Map<TObject, TObject>>
        implements ContainerAccessibleObject, ContainerWriteableObject, IterableObject{

    private static final Prelude.Ref SIZE_DECL = Prelude.ref("Dictionary.size");
    private static final Prelude.Ref REMOVE_DECL = Prelude.ref("Dictionary.remove");
    private static final Prelude.Ref HAS_DECL = Prelude.ref("Dictionary.has");
    private static final Prelude.Ref KEYS_DECL = Prelude.ref("Dictionary.keys");
    private static final Prelude.Ref VALUES_DECL = Prelude.ref("Dictionary.values");
    private static final Prelude.Ref MERGE_DECL = Prelude.ref("Dictionary.merge");

    public static final Type TYPE =
            Type.newBuilder("Dictionary")
                    .addMember(Member.of(Visibility.PUBLIC, false, "merge", new MergeStaticMethod()))
                    .setConstructor((env, params) -> {
                        TObject value = params.get(0);

                        if (value == Null.INSTANCE) {
                            return new TDictionary();
                        }

                        if (value instanceof TDictionary other){
                            return new TDictionary(new LinkedHashMap<>(other.value));
                        }

                        env.reportRuntimeError("can not convert " + value.getType() + " to Dictionary");
                        return null;
                    })
                    .build();

    public static final Type ITR_TYPE =
            Type.newBuilder("DictionaryIterator")
                    .setAbstract(true)
                    .setConstructor((env, params) -> { throw new AssertionError(); })
                    .build();

    private final Map<String, Member> methods;

    @JITSensitive
    public TDictionary(Map<TObject, TObject> value) {
        super(value);
        methods = new HashMap<>(Map.of(
                "size", Member.of(Visibility.PUBLIC, false, "size", new SizeMethod()),
                "has", Member.of(Visibility.PUBLIC, false, "has", new HasMethod()),
                "remove", Member.of(Visibility.PUBLIC, false, "remove", new RemoveMethod()),
                "keys", Member.of(Visibility.PUBLIC, false, "keys", new KeysMethod()),
                "values", Member.of(Visibility.PUBLIC, false, "values", new ValuesMethod())
        ));
    }

    public TDictionary() {
        this(new LinkedHashMap<>());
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
    public  Type getType() {
        return TYPE;
    }

    @Override
    public TObject readFromContainer(TThread thread, TObject key) {
        Map<TObject, TObject> content = getValue();
        TObject value = content.get(key);
        return value != null ? value : Null.INSTANCE;
    }

    @Override
    public boolean writeToContainer(TThread thread, TObject key, TObject value) {
        Map<TObject, TObject> content = getValue();
        content.put(key, value);
        return true;
    }

    @Override
    public IteratorObject iterator() {
        // make a copy to avoid ConcurrentModificationException
        ArrayList<TObject> copy = new ArrayList<>(getValue().keySet());
        return new JCFIteratorAdapter(ITR_TYPE, copy.iterator());
    }

    @Override
    public String getDisplayName() {
        // the format of the reference implementation: {a:1,b:2}
        StringBuilder builder = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<TObject, TObject> entry : getValue().entrySet()) {
            if (!first) builder.append(',');
            first = false;
            builder.append(entry.getKey() == this ? "{...}" : entry.getKey().getDisplayName())
                    .append(':')
                    .append(entry.getValue() == this ? "{...}" : entry.getValue().getDisplayName());
        }
        return builder.append("}").toString();
    }

    private class SizeMethod extends NativeFunction {

        SizeMethod() {
            super(SIZE_DECL);
        }

        public String getName() {
            return "size";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            Map<TObject, TObject> content = TDictionary.this.getValue();
            return new TInteger(content.size());
        }
    }

    private class RemoveMethod extends NativeFunction {

        RemoveMethod() {
            super(REMOVE_DECL);
        }

        public String getName() {
            return "remove";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            Map<TObject, TObject> content = TDictionary.this.getValue();
            TObject removed = content.remove(args.get(0));
            return removed != null ? removed : Null.INSTANCE;
        }
    }

    private class HasMethod extends NativeFunction {

        HasMethod() {
            super(HAS_DECL);
        }

        public String getName() {
            return "has";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            Map<TObject, TObject> content = TDictionary.this.getValue();
            return TBoolean.of(content.containsKey(args.get(0)));
        }
    }

    private class KeysMethod extends NativeFunction {

        KeysMethod() {
            super(KEYS_DECL);
        }

        public String getName() {
            return "keys";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            Map<TObject, TObject> content = TDictionary.this.getValue();
            return new TArray(new ArrayList<>(content.keySet()));
        }
    }

    private class ValuesMethod extends NativeFunction {

        ValuesMethod() {
            super(VALUES_DECL);
        }

        public String getName() {
            return "values";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            Map<TObject, TObject> content = TDictionary.this.getValue();
            return new TArray(new ArrayList<>(content.values()));
        }
    }

    /** merge(first, second): a new dictionary with the entries of both, those of second win. */
    private static class MergeStaticMethod extends NativeFunction {

        MergeStaticMethod() {
            super(MERGE_DECL);
        }

        @Override
        public String getName() {
            return "merge";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            if (!(arguments.get(0) instanceof TDictionary first)) {
                env.reportRuntimeError("argument 'first' of Dictionary.merge must be a Dictionary; got " + arguments.get(0).getType().getName());
                return null;
            }
            if (!(arguments.get(1) instanceof TDictionary second)) {
                env.reportRuntimeError("argument 'second' of Dictionary.merge must be a Dictionary; got " + arguments.get(1).getType().getName());
                return null;
            }
            Map<TObject, TObject> merged = new LinkedHashMap<>(first.getValue());
            merged.putAll(second.getValue());
            return new TDictionary(merged);
        }
    }

}
