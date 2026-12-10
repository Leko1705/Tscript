package com.tscript.runtime.view;

import com.tscript.runtime.typing.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An object with public attributes created by the runtime, e.g. the event objects of the
 * canvas ({@code canvas.MouseMoveEvent} with the attributes x, y, buttons, ...).
 */
public final class RecordObject implements TObject {

    private final Type type;
    private final Map<String, Member> members = new LinkedHashMap<>();

    public RecordObject(Type type) {
        this.type = type;
    }

    public RecordObject put(String name, TObject value) {
        members.put(name, Member.of(Visibility.PUBLIC, true, name, value));
        return this;
    }

    @Override
    public Type getType() {
        return type;
    }

    @Override
    public Iterable<Member> getMembers() {
        return members.values();
    }

    @Override
    public Member loadMember(String name) {
        return members.get(name);
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
