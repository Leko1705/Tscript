package com.tscript.intellij.web;

import com.intellij.openapi.components.*;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

/**
 * The web-tscript mode of a project: the editor checks Tscript files against the language of the
 * reference implementation (web-tscript) and marks the features it does not support. The mode
 * only affects the editor, not the compiler or the runtime.
 */
@Service(Service.Level.PROJECT)
@State(name = "TscriptWebMode", storages = @Storage("tscript.xml"))
public final class TscriptWebModeSettings implements PersistentStateComponent<TscriptWebModeSettings.State> {

    public static final class State {
        /** Whether the web-tscript mode is on. */
        public boolean enabled = false;
        /** Whether unquoted dictionary keys ({a: 1}) are reported in web-tscript mode. */
        public boolean warnUnquotedKeys = true;
    }

    private State state = new State();

    public static @NotNull TscriptWebModeSettings getInstance(@NotNull Project project) {
        return project.getService(TscriptWebModeSettings.class);
    }

    public static boolean isEnabled(@NotNull Project project) {
        return getInstance(project).state.enabled;
    }

    public boolean isEnabled() {
        return state.enabled;
    }

    public void setEnabled(boolean enabled) {
        state.enabled = enabled;
    }

    public boolean isWarnUnquotedKeys() {
        return state.warnUnquotedKeys;
    }

    public void setWarnUnquotedKeys(boolean warn) {
        state.warnUnquotedKeys = warn;
    }

    @Override
    public @NotNull State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
    }
}
