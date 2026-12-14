package com.tscript.intellij.formatter;

import com.intellij.application.options.CodeStyleAbstractConfigurable;
import com.intellij.application.options.CodeStyleAbstractPanel;
import com.intellij.application.options.IndentOptionsEditor;
import com.intellij.application.options.SmartIndentOptionsEditor;
import com.intellij.application.options.TabbedLanguageCodeStylePanel;
import com.intellij.lang.Language;
import com.intellij.psi.codeStyle.*;
import com.tscript.intellij.lang.TscriptLanguage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TscriptLanguageCodeStyleSettingsProvider extends LanguageCodeStyleSettingsProvider {

    @Override
    public @NotNull Language getLanguage() {
        return TscriptLanguage.INSTANCE;
    }

    @Override
    public void customizeSettings(@NotNull CodeStyleSettingsCustomizable consumer, @NotNull SettingsType settingsType) {
        if (settingsType == SettingsType.SPACING_SETTINGS) {
            consumer.showStandardOptions(
                    "SPACE_AROUND_ASSIGNMENT_OPERATORS",
                    "SPACE_AROUND_ADDITIVE_OPERATORS",
                    "SPACE_AROUND_MULTIPLICATIVE_OPERATORS",
                    "SPACE_AROUND_SHIFT_OPERATORS",
                    "SPACE_AROUND_EQUALITY_OPERATORS",
                    "SPACE_AROUND_RELATIONAL_OPERATORS",
                    "SPACE_BEFORE_METHOD_CALL_PARENTHESES",
                    "SPACE_BEFORE_METHOD_PARENTHESES",
                    "SPACE_WITHIN_PARENTHESES",
                    "SPACE_WITHIN_BRACKETS",
                    "SPACE_BEFORE_COMMA",
                    "SPACE_AFTER_COMMA");
            consumer.showCustomOption(TscriptCodeStyleSettings.class, "SPACE_AROUND_EQ_IN_NAMED_ARGUMENTS",
                    "Around '=' in named arguments, default values and closures",
                    CodeStyleSettingsCustomizableOptions.getInstance().SPACES_AROUND_OPERATORS);
        }
        else if (settingsType == SettingsType.BLANK_LINES_SETTINGS) {
            consumer.showStandardOptions("KEEP_BLANK_LINES_IN_CODE");
        }
    }

    @Override
    public @Nullable CustomCodeStyleSettings createCustomSettings(@NotNull CodeStyleSettings settings) {
        return new TscriptCodeStyleSettings(settings);
    }

    @Override
    protected void customizeDefaults(@NotNull CommonCodeStyleSettings commonSettings,
                                     @NotNull CommonCodeStyleSettings.IndentOptions indentOptions) {
        indentOptions.INDENT_SIZE = 4;
        indentOptions.CONTINUATION_INDENT_SIZE = 8;
        indentOptions.TAB_SIZE = 4;
        commonSettings.KEEP_BLANK_LINES_IN_CODE = 2;
    }

    @Override
    public @Nullable IndentOptionsEditor getIndentOptionsEditor() {
        return new SmartIndentOptionsEditor();
    }

    @Override
    public @Nullable String getCodeSample(@NotNull SettingsType settingsType) {
        return """
                import utils;

                class Point {
                public:
                    var x: Integer | Real, y;
                    constructor(x = 0, y = 0) {
                        this.x = x;
                        this.y = y;
                    }
                    function length() {
                        return (x ^ 2 + y ^ 2) ^ 0.5;
                    }
                }

                function sum(values) {
                    var result = 0;
                    for var v in values do {
                        if v typeof Integer and v > 0 then
                            result += v;
                        else if v == null then
                            continue;
                    }
                    return result;
                }

                var p = Point(3, y = 4);
                var data = {1: [1, 2, 3], "key": 0:10};
                print(sum([1, 2, 3]) << 1);
                """;
    }

    @Override
    public @NotNull CodeStyleConfigurable createConfigurable(@NotNull CodeStyleSettings baseSettings,
                                                             @NotNull CodeStyleSettings modelSettings) {
        return new CodeStyleAbstractConfigurable(baseSettings, modelSettings, "Tscript") {
            @Override
            protected @NotNull CodeStyleAbstractPanel createPanel(@NotNull CodeStyleSettings settings) {
                return new TabbedLanguageCodeStylePanel(TscriptLanguage.INSTANCE, getCurrentSettings(), settings) {
                    @Override
                    protected void initTabs(CodeStyleSettings settings) {
                        addIndentOptionsTab(settings);
                        addSpacesTab(settings);
                        addBlankLinesTab(settings);
                    }
                };
            }
        };
    }

    @Override
    public @Nullable String getConfigurableDisplayName() {
        return "Tscript";
    }
}
