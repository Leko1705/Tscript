package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.typing.*;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

class APIUtils {

    /**
     * Whether code outside of the class's module may use the public members of the class: it is
     * public (as are the classes it is nested in) and its package is exported. The classes that
     * public methods return are often not ({@code Socket.getOutputStream()} returns a private
     * {@code Socket$SocketOutputStream}, {@code List.of(...)} an {@code ImmutableCollections$List12}).
     */
    static boolean isAccessible(Class<?> clazz) {
        for (Class<?> c = clazz; c != null; c = c.getDeclaringClass()) {
            if (!Modifier.isPublic(c.getModifiers())) return false;
        }
        return clazz.getModule().isExported(clazz.getPackageName());
    }

    /**
     * The method to call for a public method: the method itself if its class is accessible, else
     * the same method of an accessible super class or interface (the one that the Java compiler
     * would call), else the method if it can be made accessible (classes of a project's jars),
     * else null: it can not be called.
     */
    static Method accessible(Method method) {
        if (Modifier.isPublic(method.getModifiers()) && isAccessible(method.getDeclaringClass())) return method;
        Deque<Class<?>> todo = new ArrayDeque<>();
        Set<Class<?>> seen = new HashSet<>();
        todo.add(method.getDeclaringClass());
        while (!todo.isEmpty()) {
            Class<?> c = todo.poll();
            if (!seen.add(c)) continue;
            if (c != method.getDeclaringClass() && isAccessible(c)) {
                try {
                    Method candidate = c.getMethod(method.getName(), method.getParameterTypes());
                    if (isAccessible(candidate.getDeclaringClass())) return candidate;
                }
                catch (NoSuchMethodException ignored) {
                    // not a method of this type
                }
            }
            if (c.getSuperclass() != null) todo.add(c.getSuperclass());
            todo.addAll(List.of(c.getInterfaces()));
        }
        return method.trySetAccessible() ? method : null;
    }

    /** Whether a constructor or field can be used: it is public in an accessible class, or it can be made accessible. */
    static <T extends AccessibleObject & Member> boolean usable(T member) {
        if (Modifier.isPublic(member.getModifiers()) && isAccessible(member.getDeclaringClass())) return true;
        if (!Modifier.isPublic(member.getModifiers()) && !Modifier.isProtected(member.getModifiers())
                && member instanceof Constructor<?>) {
            return false; // private and package private constructors stay private
        }
        return member.trySetAccessible();
    }

    protected static Visibility visibility(int modifiers) {
        if (Modifier.isPublic(modifiers))
            return Visibility.PUBLIC;
        if (Modifier.isProtected(modifiers))
            return Visibility.PROTECTED;
        return Visibility.PRIVATE;
    }


    protected static Object validate(Class<?> expected, TObject got) {
        if (expected == Integer.TYPE || expected == Integer.class) {
            return got.getType() == TInteger.TYPE
                    ? ((TInteger)got).getValue()
                    : null;
        }
        if (expected == Long.TYPE || expected == Long.class) {
            return got.getType() == TInteger.TYPE
                    ? ((TInteger)got).getValue().longValue()
                    : null;
        }
        if (expected == Double.TYPE || expected == Double.class) {
            return got.getType() == TReal.TYPE
                    ? ((TReal) got).getValue()
                    : null;
        }
        if (expected == Float.TYPE || expected == Float.class) {
            return got.getType() == TReal.TYPE
                    ? ((TReal)got).getValue().floatValue()
                    : null;
        }
        if (expected == Boolean.TYPE || expected == Boolean.class) {
            return got.getType() == TBoolean.TYPE
                    ? ((TBoolean)got).getValue()
                    : null;
        }
        if (expected == Byte.TYPE || expected == Byte.class) {
            return got.getType() == TInteger.TYPE
                    ? ((TInteger)got).getValue().byteValue()
                    : null;
        }
        if (expected == Short.TYPE || expected == Short.class) {
            return got.getType() == TInteger.TYPE
                    ? ((TInteger)got).getValue().shortValue()
                    : null;
        }
        if (expected == Character.TYPE || expected == Character.class) {
            return got.getType() == TString.TYPE
                    ? ((TString)got).getValue().charAt(0)
                    : null;
        }
        // a reference type such as Object, Number, CharSequence or Comparable: the natural
        // Java value of the argument (Integer, Double, Boolean, String or the Java object)
        Object candidate = naturalJavaValue(got);
        return candidate != null && expected.isAssignableFrom(candidate.getClass())
                ? candidate
                : null;
    }

    private static Object naturalJavaValue(TObject got) {
        if (got instanceof JavaInstanceObject) return ((JavaInstanceObject) got).instance;
        if (got.getType() == TInteger.TYPE) return ((TInteger) got).getValue();
        if (got.getType() == TReal.TYPE) return ((TReal) got).getValue();
        if (got.getType() == TBoolean.TYPE) return ((TBoolean) got).getValue();
        if (got.getType() == TString.TYPE) return ((TString) got).getValue();
        return null;
    }

    protected static Class<?> getClassOf(TObject obj){
        if (obj == Null.INSTANCE || obj.getType() == Null.INSTANCE) return Void.class;
        if (obj.getType() == TInteger.TYPE) return Integer.class;
        if (obj.getType() == TReal.TYPE) return Double.class;
        if (obj.getType() == TBoolean.TYPE) return Boolean.class;
        if (obj.getType() == TString.TYPE) return String.class;
        if (obj instanceof JavaInstanceObject o)
            return o.instance.getClass();
        // a Tscript value without a Java counterpart (an Array, a Function, ...): no overload takes it
        return null;
    }

    protected static TObject toTObject(Object obj, TscriptVM vm) {

        if (obj == null){
            return Null.INSTANCE;
        }

        if (obj instanceof Integer i) {
            return new TInteger(i);
        }

        if (obj instanceof Long l) {
            return new TReal(l.doubleValue());
        }

        if (obj instanceof Double d) {
            return new TReal(d);
        }

        if (obj instanceof Float f) {
            return new TReal(f.doubleValue());
        }

        if (obj instanceof Short s) {
            return new TInteger(s.intValue());
        }

        if (obj instanceof Byte b) {
            return new TInteger(b.intValue());
        }

        if (obj instanceof Boolean b) {
            return TBoolean.of(b);
        }

        if (obj instanceof Character c) {
            return new TString(c.toString());
        }

        if (obj instanceof String s) {
            return new TString(s);
        }

        if (obj.getClass().isArray()) {
            // a Java array becomes a Tscript Array (a copy) of its converted elements
            int length = java.lang.reflect.Array.getLength(obj);
            java.util.List<TObject> elements = new java.util.ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                elements.add(toTObject(java.lang.reflect.Array.get(obj, i), vm));
            }
            return new TArray(elements);
        }

        JavaType type = JavaAPIStateManager.getInstance(vm)
                .getType(obj.getClass());
        return new JavaInstanceObject(type, obj, vm);
    }

    protected static String invalidType(Class<?> expected, TObject got){
        String expectedName = expected.getName();

        if (expected == Integer.TYPE) expectedName = "Integer";
        if (expected == Long.TYPE) expectedName = "Long";
        if (expected == Double.TYPE) expectedName = "Double";
        if (expected == Float.TYPE) expectedName = "Float";
        if (expected == Short.TYPE) expectedName = "Short";
        if (expected == Byte.TYPE) expectedName = "Byte";
        if (expected == Boolean.TYPE) expectedName = "Boolean";
        if (expected == Character.TYPE) expectedName = "Character";
        if (expected == String.class) expectedName = "String";

        return "invalid parameter type: expected Type<" + expectedName + "> but got: " + got.getType().getDisplayName();
    }

    protected static String primitiveNotNullableError(Class<?> clazz){
        return "primitive type '" + clazz.getName() + "' is not nullable";
    }

    protected static Object[] prepareParameters(Invokable invokable, List<TObject> args){
        Class<?>[] expectedTypes = invokable.getParameterTypes();
        Object[] prepared = new Object[expectedTypes.length];

        Iterator<TObject> iterator = args.iterator();
        for (int i = 0; i < expectedTypes.length; i++) {
            Class<?> expected = expectedTypes[i];
            TObject got = iterator.next();

            if (expected.isPrimitive() && got == Null.INSTANCE) {
                throw new RuntimeException(APIUtils.primitiveNotNullableError(expected));
            }

            Object arg = APIUtils.validate(expected, got);
            if (arg == null && got != Null.INSTANCE) {
                throw new RuntimeException(APIUtils.invalidType(expected, got));
            }

            prepared[i] = arg;
        }

        return prepared;
    }

    protected static String requirePositionalArgsMsg(){
        return "java callable elements require positional arguments";
    }

}
