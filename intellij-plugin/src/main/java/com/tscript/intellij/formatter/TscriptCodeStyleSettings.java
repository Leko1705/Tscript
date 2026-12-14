package com.tscript.intellij.formatter;

import com.intellij.psi.codeStyle.CodeStyleSettings;
import com.intellij.psi.codeStyle.CustomCodeStyleSettings;

/** The Tscript specific code style settings. */
public class TscriptCodeStyleSettings extends CustomCodeStyleSettings {

    /**
     * Spaces around '=' in named arguments ({@code f(x = 3)}), default values of parameters
     * ({@code function f(x = 3)}) and closures ({@code function [n = 1]()}), Kotlin style.
     * Independent of the spaces around assignment operators: off is Python style {@code f(x=3)}.
     */
    public boolean SPACE_AROUND_EQ_IN_NAMED_ARGUMENTS = true;

    public TscriptCodeStyleSettings(CodeStyleSettings container) {
        super("TscriptCodeStyleSettings", container);
    }
}
