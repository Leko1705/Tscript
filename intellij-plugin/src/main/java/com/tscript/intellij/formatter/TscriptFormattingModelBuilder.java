package com.tscript.intellij.formatter;

import com.intellij.formatting.*;
import com.intellij.psi.codeStyle.CodeStyleSettings;
import com.intellij.psi.codeStyle.CommonCodeStyleSettings;
import com.intellij.psi.tree.TokenSet;
import com.tscript.intellij.lang.TscriptLanguage;
import org.jetbrains.annotations.NotNull;

import static com.tscript.intellij.lexer.TscriptTokenTypes.*;
import static com.tscript.intellij.parser.TscriptElementTypes.*;

public class TscriptFormattingModelBuilder implements FormattingModelBuilder {

    private static final TokenSet KEYWORDS_FOLLOWED_BY_SPACE = TokenSet.create(
            IF, WHILE, FOR, SWITCH, RETURN, THROW, VAR, CONST, CLASS, ENUM, NAMESPACE, MODULE, IMPORT, FROM, USE,
            CASE, NATIVE, ABSTRACT, STATIC, OVERRIDDEN, CATCH, IN, THEN, DO, ELSE, TRY, DEFAULT, NOT, TYPEOF, AND, OR, XOR);
    private static final TokenSet KEYWORDS_PRECEDED_BY_SPACE = TokenSet.create(THEN, DO, IN, ELSE, CATCH, AND, OR, XOR);
    private static final TokenSet BRACED_BODIES = TokenSet.create(BLOCK, CLASS_BODY, NAMESPACE_BODY, ENUM_BODY, SWITCH_BODY);

    @Override
    public @NotNull FormattingModel createModel(@NotNull FormattingContext context) {
        CodeStyleSettings settings = context.getCodeStyleSettings();
        SpacingBuilder spacing = createSpacingBuilder(settings);
        TscriptFormattingBlock root = new TscriptFormattingBlock(context.getNode(), null, null, Indent.getNoneIndent(), spacing);
        return FormattingModelProvider.createFormattingModelForPsiFile(context.getContainingFile(), root, settings);
    }

    static SpacingBuilder createSpacingBuilder(CodeStyleSettings settings) {
        CommonCodeStyleSettings common = settings.getCommonSettings(TscriptLanguage.INSTANCE);
        return new SpacingBuilder(settings, TscriptLanguage.INSTANCE)
                // punctuation
                .before(SEMI).none()
                .before(COMMA).spaceIf(common.SPACE_BEFORE_COMMA)
                .after(COMMA).spaceIf(common.SPACE_AFTER_COMMA)
                .around(DOT).none()
                // colons
                .aroundInside(COLON, RANGE_EXPR).none()
                .beforeInside(COLON, VISIBILITY_LABEL).none()
                .beforeInside(COLON, CLASS_DECL).none()
                .afterInside(COLON, CLASS_DECL).spaces(1)
                .beforeInside(COLON, DICT_ENTRY).none()
                .afterInside(COLON, DICT_ENTRY).spaces(1)
                .afterInside(COLON, SUPER_CONSTRUCTOR_CALL).spaces(1)
                .before(SUPER_CONSTRUCTOR_CALL).none()
                .between(SUPER, ARGUMENT_LIST).none()
                // parentheses
                .before(ARGUMENT_LIST).spaceIf(common.SPACE_BEFORE_METHOD_CALL_PARENTHESES)
                .between(IDENTIFIER, PARAMETER_LIST).spaceIf(common.SPACE_BEFORE_METHOD_PARENTHESES)
                .between(CONSTRUCTOR, PARAMETER_LIST).spaceIf(common.SPACE_BEFORE_METHOD_PARENTHESES)
                .between(FUNCTION, CLOSURE_LIST).spaces(1)
                .between(FUNCTION, PARAMETER_LIST).none()
                .between(CLOSURE_LIST, PARAMETER_LIST).none()
                .after(LPAREN).spaceIf(common.SPACE_WITHIN_PARENTHESES)
                .before(RPAREN).spaceIf(common.SPACE_WITHIN_PARENTHESES)
                .afterInside(LBRACKET, TokenSet.create(ARRAY_LITERAL, INDEX_EXPR, CLOSURE_LIST)).spaceIf(common.SPACE_WITHIN_BRACKETS)
                .beforeInside(RBRACKET, TokenSet.create(ARRAY_LITERAL, INDEX_EXPR, CLOSURE_LIST)).spaceIf(common.SPACE_WITHIN_BRACKETS)
                .beforeInside(LBRACKET, INDEX_EXPR).none()
                .afterInside(LBRACE, DICT_LITERAL).none()
                .beforeInside(RBRACE, DICT_LITERAL).none()
                // braces
                .before(BRACED_BODIES).spaces(1)
                .before(BLOCK).spaces(1)
                // operators
                .around(ASSIGN_OPERATORS).spaceIf(common.SPACE_AROUND_ASSIGNMENT_OPERATORS)
                .aroundInside(EQ_ASSIGN, TokenSet.create(PARAMETER, CLOSURE, NAMED_ARGUMENT)).spaceIf(common.SPACE_AROUND_ASSIGNMENT_OPERATORS)
                .afterInside(TokenSet.create(PLUS, MINUS), PREFIX_EXPR).none()
                .around(TokenSet.create(PLUS, MINUS)).spaceIf(common.SPACE_AROUND_ADDITIVE_OPERATORS)
                .around(TokenSet.create(MUL, DIV, IDIV, MOD, POW)).spaceIf(common.SPACE_AROUND_MULTIPLICATIVE_OPERATORS)
                .around(TokenSet.create(SHIFT_AL, SHIFT_AR, SHIFT_LR)).spaceIf(common.SPACE_AROUND_SHIFT_OPERATORS)
                .around(TokenSet.create(EQUALS, NOT_EQUALS)).spaceIf(common.SPACE_AROUND_EQUALITY_OPERATORS)
                .around(TokenSet.create(LESS, GREATER, LESS_EQ, GREATER_EQ)).spaceIf(common.SPACE_AROUND_RELATIONAL_OPERATORS)
                // keywords
                .before(KEYWORDS_PRECEDED_BY_SPACE).spaces(1)
                .afterInside(TYPEOF, BINARY_EXPR).spaces(1)
                .beforeInside(TYPEOF, BINARY_EXPR).spaces(1)
                .between(RETURN, SEMI).none()
                .after(KEYWORDS_FOLLOWED_BY_SPACE).spaces(1)
                .beforeInside(WHILE, DO_WHILE_STMT).spaces(1)
                .after(FUNCTION).spaces(1)
                .between(SUPER, DOT).none();
    }
}
