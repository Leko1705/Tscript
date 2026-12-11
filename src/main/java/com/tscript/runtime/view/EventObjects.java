package com.tscript.runtime.view;

import com.tscript.runtime.typing.*;

import java.util.ArrayList;
import java.util.List;

/**
 * The event classes of the canvas ({@code canvas.MouseMoveEvent}, {@code canvas.MouseButtonEvent},
 * {@code canvas.KeyboardEvent}, {@code canvas.ResizeEvent}) and the creation of event objects.
 */
public final class EventObjects {

    private EventObjects() {
    }

    public static final Type MOUSE_MOVE_EVENT = eventType("canvas.MouseMoveEvent");
    public static final Type MOUSE_BUTTON_EVENT = eventType("canvas.MouseButtonEvent");
    public static final Type KEYBOARD_EVENT = eventType("canvas.KeyboardEvent");
    public static final Type RESIZE_EVENT = eventType("canvas.ResizeEvent");

    private static Type eventType(String name) {
        return Type.newBuilder(name).setAbstract(true).setConstructor((env, args) -> {
            env.reportRuntimeError(name + " objects are created by the canvas");
            return null;
        }).build();
    }

    /** Modifier keys. */
    public static final int SHIFT = 1, CONTROL = 2, ALT = 4, META = 8;
    /** Mouse buttons: bits of the buttons mask and indices of {@link #BUTTON_NAMES}. */
    public static final int LEFT = 0, MIDDLE = 1, RIGHT = 2;
    public static final String[] BUTTON_NAMES = {"left", "middle", "right"};

    private static TArray buttons(int mask) {
        List<TObject> names = new ArrayList<>();
        for (int i = 0; i < BUTTON_NAMES.length; i++)
            if ((mask & (1 << i)) != 0) names.add(new TString(BUTTON_NAMES[i]));
        return new TArray(names);
    }

    private static RecordObject modifiers(RecordObject event, int modifiers) {
        return event.put("shift", TBoolean.of((modifiers & SHIFT) != 0))
                .put("control", TBoolean.of((modifiers & CONTROL) != 0))
                .put("alt", TBoolean.of((modifiers & ALT) != 0))
                .put("meta", TBoolean.of((modifiers & META) != 0));
    }

    public static TObject mouseMove(int x, int y, int buttonsMask, int modifiers) {
        RecordObject event = new RecordObject(MOUSE_MOVE_EVENT)
                .put("x", new TInteger(x))
                .put("y", new TInteger(y))
                .put("buttons", buttons(buttonsMask));
        return modifiers(event, modifiers);
    }

    public static TObject mouseButton(int x, int y, int button, int buttonsMask, int modifiers) {
        RecordObject event = new RecordObject(MOUSE_BUTTON_EVENT)
                .put("x", new TInteger(x))
                .put("y", new TInteger(y))
                .put("button", new TString(BUTTON_NAMES[Math.max(0, Math.min(2, button))]))
                .put("buttons", buttons(buttonsMask));
        return modifiers(event, modifiers);
    }

    public static TObject keyboard(String key, int modifiers) {
        return modifiers(new RecordObject(KEYBOARD_EVENT).put("key", new TString(key)), modifiers);
    }

    public static TObject resize(int width, int height) {
        return new RecordObject(RESIZE_EVENT)
                .put("width", new TInteger(width))
                .put("height", new TInteger(height));
    }
}
