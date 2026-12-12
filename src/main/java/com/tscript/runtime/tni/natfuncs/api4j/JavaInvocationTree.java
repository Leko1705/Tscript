package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.typing.TObject;

import java.util.*;

class JavaInvocationTree {


    private static class Node {

        private Invokable invokable;
        private final Map<Class<?>, Node> children = new HashMap<>();

        public void put(Iterator<Class<?>> itr, Invokable invokable) {
            if (!itr.hasNext()) {
                if (this.invokable != null) return;
                this.invokable = invokable;
                return;
            }
            Node node = children.computeIfAbsent(itr.next(), k -> new Node());
            node.put(itr, invokable);
        }

        public Invokable getMethod(List<TObject> args, int index) {
            if (index == args.size()) return invokable;
            Class<?> clazz = APIUtils.getClassOf(args.get(index));
            if (clazz == null) return null;
            if (clazz == Void.class) {
                // null is an argument for every parameter of a reference type
                for (Map.Entry<Class<?>, Node> entry : children.entrySet()) {
                    if (isBoxedPrimitive(entry.getKey())) continue;
                    Invokable found = entry.getValue().getMethod(args, index + 1);
                    if (found != null) return found;
                }
                return null;
            }
            Node child = children.get(clazz);
            if (child != null) {
                Invokable found = child.getMethod(args, index + 1);
                if (found != null) return found;
            }
            for (Map.Entry<Class<?>, Node> entry : children.entrySet()) {
                if (entry.getKey() != clazz && entry.getKey().isAssignableFrom(clazz)) {
                    Invokable found = entry.getValue().getMethod(args, index + 1);
                    if (found != null) return found;
                }
            }
            // an Integer is also an argument for long, short and byte parameters, a Real for float ones
            for (Class<?> converted : CONVERSIONS.getOrDefault(clazz, List.of())) {
                Node node = children.get(converted);
                if (node == null) continue;
                Invokable found = node.getMethod(args, index + 1);
                if (found != null) return found;
            }
            return null;
        }


    }


    private static final Map<Class<?>, List<Class<?>>> CONVERSIONS = Map.of(
            Integer.class, List.of(Long.class, Short.class, Byte.class),
            Double.class, List.of(Float.class));

    private static boolean isBoxedPrimitive(Class<?> c) {
        return c == Integer.class || c == Long.class || c == Float.class || c == Double.class || c == Boolean.class
                || c == Character.class || c == Byte.class || c == Short.class;
    }

    private final Node root = new Node();

    void add(Invokable invokable) {
        Iterator<Class<?>> itr = List.of(invokable.getParameterTypes()).iterator();
        itr = new ClassPutterItr(itr);
        root.put(itr, invokable);
    }

    Invokable getMethod(Iterator<TObject> params) {
        List<TObject> args = new ArrayList<>();
        params.forEachRemaining(args::add);
        return root.getMethod(args, 0);
    }


    private static class ClassPutterItr implements Iterator<Class<?>> {

        private final Iterator<Class<?>> itr;

        private ClassPutterItr(Iterator<Class<?>> itr) {
            this.itr = itr;
        }

        @Override
        public boolean hasNext() {
            return itr.hasNext();
        }

        @Override
        public Class<?> next() {
            Class<?> clazz = itr.next();

            if (!clazz.isPrimitive() && clazz != Void.class)
                return clazz;

            if (clazz == Integer.TYPE) return Integer.class;
            if (clazz == Long.TYPE) return Long.class;
            if (clazz == Float.TYPE) return Float.class;
            if (clazz == Double.TYPE) return Double.class;
            if (clazz == Boolean.TYPE) return Boolean.class;
            if (clazz == Character.TYPE) return Character.class;
            if (clazz == Byte.TYPE) return Byte.class;
            if (clazz == Short.TYPE) return Short.class;
            if (clazz == Void.TYPE) return Void.class;
            return null;
        }
    }

}
