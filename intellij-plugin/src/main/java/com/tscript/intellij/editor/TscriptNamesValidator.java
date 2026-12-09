package com.tscript.intellij.editor;

import com.intellij.lang.refactoring.NamesValidator;
import com.intellij.openapi.project.Project;
import com.tscript.intellij.lexer.TscriptLexer;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;

public class TscriptNamesValidator implements NamesValidator {

    @Override
    public boolean isKeyword(@NotNull String name, Project project) {
        return TscriptTokenTypes.KEYWORD_MAP.containsKey(name);
    }

    @Override
    public boolean isIdentifier(@NotNull String name, Project project) {
        if (name.contains(".")) {
            // module names
            for (String part : name.split("\\.", -1)) {
                if (!TscriptLexer.isValidIdentifier(part)) return false;
            }
            return true;
        }
        return TscriptLexer.isValidIdentifier(name);
    }
}
