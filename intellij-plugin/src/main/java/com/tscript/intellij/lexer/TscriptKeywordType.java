package com.tscript.intellij.lexer;

import org.jetbrains.annotations.NotNull;

public final class TscriptKeywordType extends TscriptTokenType {

    private final String keyword;

    public TscriptKeywordType(@NotNull String keyword) {
        super(keyword.toUpperCase());
        this.keyword = keyword;
    }

    public @NotNull String getKeyword() {
        return keyword;
    }
}
