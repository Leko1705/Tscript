package com.tscript.runtime.tni.natfuncs.api4j;

import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.typing.Member;
import com.tscript.runtime.typing.TObject;
import com.tscript.runtime.typing.Type;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

class JavaInstanceObject implements TObject {

    private final JavaType type;
    protected final Object instance;

    private final List<Member> content = new ArrayList<>();

    protected JavaInstanceObject(JavaType type, Object instance, TscriptVM vm) {
        this.type = Objects.requireNonNull(type);
        this.instance = Objects.requireNonNull(instance);
        Map<String, JavaMethod> methods = new LinkedHashMap<>();
        init(type.clazz, vm, methods);
        content.addAll(methods.values());
    }

    private void init(Class<?> clazz, TscriptVM vm, Map<String, JavaMethod> methods) {
        // the public fields of the class and its super classes
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && Modifier.isPublic(field.getModifiers()) && APIUtils.usable(field)) {
                    content.add(new JavaField(field, instance, vm));
                }
            }
        }

        // the public methods, also those of interfaces (default methods); each is called
        // through an accessible class or interface that declares it
        Set<String> signatures = new HashSet<>();
        for (Method method : clazz.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.isBridge()) continue;
            if (!signatures.add(method.getName() + java.util.Arrays.toString(method.getParameterTypes()))) continue;
            Method callable = APIUtils.accessible(method);
            if (callable == null) continue;
            JavaMethod javaMethod = methods.computeIfAbsent(method.getName(), name -> new JavaMethod(name, this));
            javaMethod.extend(callable);
        }
    }

    @Override
    public Type getType() {
        return type;
    }

    @Override
    public Iterable<Member> getMembers() {
        return content;
    }

    @Override
    public String toString() {
        return getDisplayName();
    }

}

