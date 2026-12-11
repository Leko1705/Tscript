package com.tscript.runtime.tni.natfuncs.std;

import com.tscript.runtime.tni.Environment;

import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * The dialogs of alert, confirm and prompt: message boxes, or the console if there is no
 * display (or the system property {@code tscript.dialogs} is {@code console}).
 */
final class Dialogs {

    private Dialogs() {
    }

    private static BufferedReader reader;

    static boolean useConsole() {
        return GraphicsEnvironment.isHeadless() || "console".equals(System.getProperty("tscript.dialogs"));
    }

    private static PrintStream out(Environment env) {
        return env.getCurrentThread().getVM().getOut();
    }

    static synchronized String readLine() {
        try {
            if (reader == null) reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            return reader.readLine();
        }
        catch (IOException e) {
            return null;
        }
    }

    static void alert(Environment env, String message) {
        out(env).println("[alert] " + message);
    }

    static boolean confirm(Environment env, String message) {
        PrintStream out = out(env);
        out.print("[confirm] " + message + " (y/n) ");
        out.flush();
        String answer = readLine();
        return answer != null && (answer.trim().equalsIgnoreCase("y") || answer.trim().equalsIgnoreCase("yes"));
    }

    /** @return the input, or null if there is none */
    static String prompt(Environment env, String message, String defaultValue) {
        PrintStream out = out(env);
        out.print("[prompt] " + message + (defaultValue.isEmpty() ? "" : " [" + defaultValue + "]") + " ");
        out.flush();
        String answer = readLine();
        if (answer == null) return null;
        return answer.isEmpty() ? defaultValue : answer;
    }
}
