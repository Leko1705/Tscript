package com.tscript.runtime.typing;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.jit.JITSensitive;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeFunction;
import com.tscript.runtime.tni.Prelude;
import com.tscript.runtime.utils.Tuple;

import java.util.*;

public class TArray extends PrimitiveObject<List<TObject>>
        implements ContainerWriteableObject, ContainerAccessibleObject, IterableObject {

    private static final Prelude.Ref PUSH_DECL = Prelude.ref("Array.push");
    private static final Prelude.Ref POP_DECL = Prelude.ref("Array.pop");
    private static final Prelude.Ref SIZE_DECL = Prelude.ref("Array.size");
    private static final Prelude.Ref INSERT_DECL = Prelude.ref("Array.insert");
    private static final Prelude.Ref REMOVE_DECL = Prelude.ref("Array.remove");
    private static final Prelude.Ref KEYS_DECL = Prelude.ref("Array.keys");
    private static final Prelude.Ref VALUES_DECL = Prelude.ref("Array.values");
    private static final Prelude.Ref SORT_DECL = Prelude.ref("Array.sort");
    private static final Prelude.Ref CONCAT_DECL = Prelude.ref("Array.concat");
    private static final Prelude.Ref SLICE_DECL = Prelude.ref("Array.slice");

    public static final Type TYPE =
            Type.newBuilder("Array")
                    .addMember(Member.of(Visibility.PUBLIC, false, "concat", new ConcatStaticMethod()))
                    .setConstructor((env, params) -> {
                        TObject size_or_other = params.get(0);

                        if (size_or_other instanceof TInteger integer) {
                            int count = integer.getValue();
                            if (count < 0) {
                                env.reportRuntimeError("the size of an Array must not be negative; got " + count);
                                return null;
                            }
                            TObject other = params.get(1);
                            ArrayList<TObject> list = new ArrayList<>(count);
                            for (int i = 0; i < count; i++) list.add(other);
                            return new TArray(list);
                        }

                        else if (size_or_other instanceof TArray other){
                            // a (shallow) copy of the other array
                            return new TArray(new ArrayList<>(other.getValue()));
                        }

                        else if (size_or_other instanceof Range range){
                            // the values of the range
                            ArrayList<TObject> values = new ArrayList<>();
                            for (long v = range.getFrom(); v < range.getTo(); v++) values.add(new TInteger((int) v));
                            return new TArray(values);
                        }

                        env.reportRuntimeError("can not convert " + size_or_other.getType().getName() + " to Array");
                        return null;
                    })
                    .build();

    public static final Type ITR_TYPE =
            Type.newBuilder("ArrayIterator")
                    .setAbstract(true)
                    .setConstructor((env, params) -> { throw new AssertionError(); })
                    .build();

    private final Map<String, Member> methods;

    @JITSensitive
    public TArray(List<TObject> value) {
        super(value);
        methods = new HashMap<>(Map.of(
                "push", Member.of(Visibility.PUBLIC, false, "push", new PushMethod()),
                "pop", Member.of(Visibility.PUBLIC, false, "pop", new PopMethod()),
                "size", Member.of(Visibility.PUBLIC, false, "size", new SizeMethod()),
                "insert", Member.of(Visibility.PUBLIC, false, "insert", new InsertMethod()),
                "remove", Member.of(Visibility.PUBLIC, false, "remove", new RemoveMethod()),
                "keys", Member.of(Visibility.PUBLIC, false, "keys", new KeysMethod()),
                "values", Member.of(Visibility.PUBLIC, false, "values", new ValuesMethod()),
                "sort", Member.of(Visibility.PUBLIC, false, "sort", new SortMethod()),
                "slice", Member.of(Visibility.PUBLIC, false, "slice", new SliceMethod())
        ));
    }

    public TArray(){
        this(new ArrayList<>());
    }

    @JITSensitive
    public TArray(TObject... value) {
        this(new ArrayList<>(List.of(value)));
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
        if (!(key instanceof TInteger || key instanceof Range)){
            thread.reportRuntimeError("invalid key " + key.getType() + ": <Integer> or <Range> expected");
            return null;
        }
        List<TObject> content = getValue();
        if (key instanceof TInteger i) {
            int index = i.getValue();
            if (index < 0 || index >= content.size()) {
                thread.reportRuntimeError("index " + index + " out of bounds for length " + content.size());
                return null;
            }
            return content.get(index);
        }
        else {
            // the range is clipped to the array, as in the reference implementation
            Range range = (Range) key;
            int from = Math.max(0, Math.min(range.getFrom(), content.size()));
            int to = Math.max(from, Math.min(range.getTo(), content.size()));
            ArrayList<TObject> subList = new ArrayList<>(content.subList(from, to));
            return new TArray(subList);
        }
    }

    @Override
    public boolean writeToContainer(TThread thread, TObject key, TObject value) {
        if (!(key instanceof TInteger i)){
            thread.reportRuntimeError("invalid key " + key.getType() + ": <Integer> expected");
            return false;
        }
        List<TObject> content = getValue();
        int index = i.getValue();
        if (index < 0 || index >= content.size()) {
            thread.reportRuntimeError("index " + index + " out of bounds for length " + content.size());
            return false;
        }
        content.set(index, value);
        return true;
    }

    @Override
    public IteratorObject iterator() {
        // make a copy to avoid ConcurrentModificationException
        ArrayList<TObject> copy = new ArrayList<>(getValue());
        return new JCFIteratorAdapter(ITR_TYPE, copy.iterator());
    }

    private class PushMethod extends NativeFunction {

        PushMethod() {
            super(PUSH_DECL);
        }

        public String getName() {
            return "push";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            List<TObject> content = TArray.this.getValue();
            content.add(args.get(0));
            return Null.INSTANCE;
        }
    }

    private class PopMethod extends NativeFunction {

        PopMethod() {
            super(POP_DECL);
        }

        public String getName() {
            return "pop";
        }
        public TObject evaluate(Environment env, List<TObject> params) {
            List<TObject> content = TArray.this.getValue();
            if (content.isEmpty()) {
                env.reportRuntimeError("can not pop an item from an empty Array");
                return null;
            }
            return content.remove(content.size()-1);
        }
    }

    private class SizeMethod extends NativeFunction {

        SizeMethod() {
            super(SIZE_DECL);
        }

        public String getName() {
            return "size";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            List<TObject> content = TArray.this.getValue();
            return new TInteger(content.size());
        }
    }

    private class InsertMethod extends NativeFunction {

        InsertMethod() {
            super(INSERT_DECL);
        }

        public String getName() {
            return "insert";
        }
        public TObject evaluate(Environment env, List<TObject> args) {
            TObject data = args.get(0);
            if (!(data instanceof TInteger i)) {
                env.reportRuntimeError("<Integer> for index expected");
                return null;
            }
            List<TObject> content = TArray.this.getValue();
            int index = i.getValue();
            if (index < 0 || index > content.size()) {
                env.reportRuntimeError("index " + index + " out of bounds for length " + content.size());
                return null;
            }
            content.add(index, args.get(1));
            return Null.INSTANCE;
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

            TObject o = args.get(0);

            if (!(o instanceof TInteger || o instanceof Range)){
                env.reportRuntimeError("invalid key " + o.getType() + ": <Integer> or <Range> expected");
                return null;
            }

            List<TObject> content = TArray.this.getValue();
            if (o instanceof TInteger i){
                content.remove((int) i.getValue());
            }
            else {
                Range range = (Range) o;
                Tuple<TInteger, TInteger> r = range.getValue();
                int from = Math.max(0, r.getFirst().getValue());
                int to = Math.min(content.size(), r.getSecond().getValue());
                content.subList(from, to).clear();
            }

            return Null.INSTANCE;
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
            List<TObject> content = TArray.this.getValue();
            return new Range(0, content.size());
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
            return TArray.this;
        }
    }

    private class SortMethod extends NativeFunction {

        SortMethod() {
            super(SORT_DECL);
        }

        @Override
        public String getName() {
            return "sort";
        }

        private static class Stop extends RuntimeException {}

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (arguments.get(0) == Null.INSTANCE){
                try {
                    getValue().sort((o1, o2) -> {

                        if (o1 instanceof TInteger i1){
                            if (o2 instanceof TInteger i2){
                                return Integer.compare(i1.getValue(), i2.getValue());
                            }
                            if (o2 instanceof TReal i2){
                                return Double.compare(i1.getValue().doubleValue(), i2.getValue());
                            }
                        }
                        else if (o1 instanceof TReal i1){
                            if (o2 instanceof TInteger i2){
                                return Double.compare(i1.getValue(), i2.getValue().doubleValue());
                            }
                            if (o2 instanceof TReal i2){
                                return Double.compare(i1.getValue(), i2.getValue());
                            }
                        }

                        env.reportRuntimeError("order-related sorting requires numeric contents only");
                        throw new Stop();
                    });
                }
                catch (Stop e) {
                    // error occurred in sort
                    return null;
                }
                return Null.INSTANCE;
            }

            if (!(arguments.get(0) instanceof Function comparator)) {
                env.reportRuntimeError("comparator must be type of Function");
                return null;
            }

            try {
                getValue().sort((o1, o2) -> {
                    TObject result = env.call(comparator, List.of(o1, o2));
                    if (result == null) throw new Stop();
                    if (result.getType() != TInteger.TYPE){
                        env.reportRuntimeError("comparator must return an Integer");
                        throw new Stop();
                    }
                    return ((TInteger)result).getValue();
                });
            }
            catch (Stop e) {
                // error occurred in sort
                return null;
            }

            return Null.INSTANCE;
        }

    }


    /**
     * slice(start, end): a new array with the items from start (inclusive) to end (exclusive).
     * As in the reference implementation (JavaScript), negative positions count from the end
     * and positions outside of the array are clipped.
     */
    private class SliceMethod extends NativeFunction {

        SliceMethod() {
            super(SLICE_DECL);
        }

        @Override
        public String getName() {
            return "slice";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {
            if (!(arguments.get(0) instanceof TInteger start)) {
                env.reportRuntimeError("argument 'start' of Array.slice must be an Integer; got " + arguments.get(0).getType().getName());
                return null;
            }
            if (!(arguments.get(1) instanceof TInteger end)) {
                env.reportRuntimeError("argument 'end' of Array.slice must be an Integer; got " + arguments.get(1).getType().getName());
                return null;
            }
            List<TObject> items = getValue();
            int size = items.size();
            int from = clip(start.getValue(), size);
            int to = clip(end.getValue(), size);
            if (to <= from) return new TArray(new ArrayList<>());
            return new TArray(new ArrayList<>(items.subList(from, to)));
        }

        private static int clip(int position, int size) {
            if (position < 0) return Math.max(0, size + position);
            return Math.min(position, size);
        }
    }

    public static class ConcatStaticMethod extends NativeFunction {

        ConcatStaticMethod() {
            super(CONCAT_DECL);
        }

        @Override
        public String getName() {
            return "concat";
        }

        @Override
        public TObject evaluate(Environment env, List<TObject> arguments) {

            if (!(arguments.get(0) instanceof TArray first)) {
                env.reportRuntimeError("Array expected; got " + arguments.get(0).getType());
                return null;
            }

            if (!(arguments.get(1) instanceof TArray second)) {
                env.reportRuntimeError("Array expected; got " + arguments.get(1).getType());
                return null;
            }

            List<TObject> concat = new ArrayList<>(first.getValue());
            concat.addAll(second.getValue());
            return new TArray(concat);
        }
    }


    @Override
    public String getDisplayName() {
        // the format of the reference implementation: [1,2,3]
        StringJoiner joiner = new StringJoiner(",", "[", "]");
        for (TObject item : getValue())
            joiner.add(item == this ? "[...]" : item.getDisplayName());
        return joiner.toString();
    }

}
