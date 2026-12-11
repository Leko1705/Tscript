package com.tscript.runtime.view;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;

/**
 * Converts AWT input events to the names and flags of the canvas events. Keys are named
 * as in JavaScript (KeyboardEvent.key), as in the reference implementation.
 */
public final class KeyNames {

    private KeyNames() {
    }

    public static String keyName(KeyEvent e) {
        String special = switch (e.getKeyCode()) {
            case KeyEvent.VK_ENTER -> "Enter";
            case KeyEvent.VK_ESCAPE -> "Escape";
            case KeyEvent.VK_BACK_SPACE -> "Backspace";
            case KeyEvent.VK_TAB -> "Tab";
            case KeyEvent.VK_DELETE -> "Delete";
            case KeyEvent.VK_INSERT -> "Insert";
            case KeyEvent.VK_LEFT, KeyEvent.VK_KP_LEFT -> "ArrowLeft";
            case KeyEvent.VK_RIGHT, KeyEvent.VK_KP_RIGHT -> "ArrowRight";
            case KeyEvent.VK_UP, KeyEvent.VK_KP_UP -> "ArrowUp";
            case KeyEvent.VK_DOWN, KeyEvent.VK_KP_DOWN -> "ArrowDown";
            case KeyEvent.VK_HOME -> "Home";
            case KeyEvent.VK_END -> "End";
            case KeyEvent.VK_PAGE_UP -> "PageUp";
            case KeyEvent.VK_PAGE_DOWN -> "PageDown";
            case KeyEvent.VK_SHIFT -> "Shift";
            case KeyEvent.VK_CONTROL -> "Control";
            case KeyEvent.VK_ALT -> "Alt";
            case KeyEvent.VK_ALT_GRAPH -> "AltGraph";
            case KeyEvent.VK_META -> "Meta";
            case KeyEvent.VK_CAPS_LOCK -> "CapsLock";
            case KeyEvent.VK_SPACE -> " ";
            default -> null;
        };
        if (special != null) return special;
        int code = e.getKeyCode();
        if (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12) return "F" + (code - KeyEvent.VK_F1 + 1);
        char c = e.getKeyChar();
        if (c != KeyEvent.CHAR_UNDEFINED && c >= 32 && c != 127) return String.valueOf(c);
        return KeyEvent.getKeyText(code);
    }

    public static int modifiers(InputEvent e) {
        int mods = 0;
        if (e.isShiftDown()) mods |= EventObjects.SHIFT;
        if (e.isControlDown()) mods |= EventObjects.CONTROL;
        if (e.isAltDown()) mods |= EventObjects.ALT;
        if (e.isMetaDown() && !(e instanceof MouseEvent)) mods |= EventObjects.META;
        return mods;
    }

    /** The button that caused a mouse event: LEFT, MIDDLE or RIGHT. */
    public static int button(MouseEvent e) {
        return switch (e.getButton()) {
            case MouseEvent.BUTTON2 -> EventObjects.MIDDLE;
            case MouseEvent.BUTTON3 -> EventObjects.RIGHT;
            default -> EventObjects.LEFT;
        };
    }

    /** The mask of the pressed buttons (bit i for button i). */
    public static int buttons(MouseEvent e) {
        int ex = e.getModifiersEx();
        int mask = 0;
        if ((ex & InputEvent.BUTTON1_DOWN_MASK) != 0) mask |= 1 << EventObjects.LEFT;
        if ((ex & InputEvent.BUTTON2_DOWN_MASK) != 0) mask |= 1 << EventObjects.MIDDLE;
        if ((ex & InputEvent.BUTTON3_DOWN_MASK) != 0) mask |= 1 << EventObjects.RIGHT;
        return mask;
    }
}
