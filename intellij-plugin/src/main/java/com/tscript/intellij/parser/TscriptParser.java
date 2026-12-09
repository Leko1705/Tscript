package com.tscript.intellij.parser;

import com.intellij.lang.ASTNode;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.PsiParser;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.TokenSet;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

import static com.tscript.intellij.lexer.TscriptTokenTypes.*;
import static com.tscript.intellij.parser.TscriptElementTypes.*;

/**
 * Recursive descent parser for Tscript. The grammar follows the compiler's {@code TscriptParser},
 * but the parser is error tolerant: it always produces a complete tree and reports problems as
 * error elements.
 */
public class TscriptParser implements PsiParser {

    @Override
    public @NotNull ASTNode parse(@NotNull IElementType root, @NotNull PsiBuilder builder) {
        PsiBuilder.Marker rootMarker = builder.mark();
        new Impl(builder).parseFile();
        rootMarker.done(root);
        return builder.getTreeBuilt();
    }

    /** Binary operator precedences, taken from the compiler's {@code TscriptPrecedenceCalculator}. */
    private static final Map<IElementType, Integer> PRECEDENCE = new HashMap<>();

    static {
        PRECEDENCE.put(POW, 71);
        PRECEDENCE.put(MUL, 70);
        PRECEDENCE.put(IDIV, 70);
        PRECEDENCE.put(DIV, 70);
        PRECEDENCE.put(MOD, 70);
        PRECEDENCE.put(PLUS, 60);
        PRECEDENCE.put(MINUS, 60);
        PRECEDENCE.put(SHIFT_AL, 50);
        PRECEDENCE.put(SHIFT_AR, 50);
        PRECEDENCE.put(SHIFT_LR, 50);
        PRECEDENCE.put(GREATER, 40);
        PRECEDENCE.put(LESS, 40);
        PRECEDENCE.put(GREATER_EQ, 40);
        PRECEDENCE.put(LESS_EQ, 40);
        PRECEDENCE.put(TYPEOF, 40);
        PRECEDENCE.put(EQUALS, 30);
        PRECEDENCE.put(NOT_EQUALS, 30);
        PRECEDENCE.put(XOR, 20);
        PRECEDENCE.put(OR, 19);
        PRECEDENCE.put(AND, 18);
        for (IElementType assign : ASSIGN_OPERATORS.getTypes()) {
            PRECEDENCE.put(assign, 0);
        }
    }

    private static final TokenSet DEFINITION_START = TokenSet.create(FUNCTION, NATIVE, CLASS, ENUM, ABSTRACT, NAMESPACE);
    private static final TokenSet MEMBER_MODIFIERS = TokenSet.create(STATIC, OVERRIDDEN);
    private static final TokenSet LITERALS = TokenSet.create(INTEGER, FLOAT, STRING, TRUE, FALSE, NULL);
    private static final TokenSet PREFIX_OPERATORS = TokenSet.create(NOT, PLUS, MINUS, TYPEOF);

    private static final class Impl {

        private final PsiBuilder b;

        Impl(PsiBuilder builder) {
            this.b = builder;
        }

        // ---------------------------------------------------------------- helpers

        private IElementType at() {
            return b.getTokenType();
        }

        private boolean at(IElementType type) {
            return b.getTokenType() == type;
        }

        private boolean at(TokenSet set) {
            return set.contains(b.getTokenType());
        }

        private boolean eof() {
            return b.eof();
        }

        private boolean consume(IElementType type) {
            if (at(type)) {
                b.advanceLexer();
                return true;
            }
            return false;
        }

        private boolean expect(IElementType type, String what) {
            if (consume(type)) return true;
            b.error(what + " expected");
            return false;
        }

        private void expectSemi() {
            expect(SEMI, "';'");
        }

        private void errorAdvance(String message) {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            m.error(message);
        }

        // ---------------------------------------------------------------- file level

        void parseFile() {
            if (at(MODULE)) parseModuleDecl();
            while (!eof()) {
                if (!parseTopLevelStatement()) {
                    errorAdvance(at(RBRACE) ? "Unmatched '}'" : "Statement expected");
                }
            }
        }

        private void parseModuleDecl() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            if (expect(IDENTIFIER, "Module name")) {
                while (at(DOT)) {
                    b.advanceLexer();
                    if (!expect(IDENTIFIER, "Identifier")) break;
                }
            }
            expectSemi();
            m.done(MODULE_DECL);
        }

        private boolean parseTopLevelStatement() {
            if (at(IMPORT)) {
                parseImport();
                return true;
            }
            if (at(FROM) && isFromImport()) {
                parseFromImport();
                return true;
            }
            if (at(MODULE)) {
                PsiBuilder.Marker m = b.mark();
                parseModuleDecl();
                m.error("The module declaration must be the first statement of a file");
                return true;
            }
            return parseStatement();
        }

        /** Checks for {@code from a.b.c import}. */
        private boolean isFromImport() {
            int i = 1;
            if (b.lookAhead(i) != IDENTIFIER) return false;
            i++;
            while (b.lookAhead(i) == DOT && b.lookAhead(i + 1) == IDENTIFIER) i += 2;
            return b.lookAhead(i) == IMPORT;
        }

        private void parseImport() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            parseImportPath();
            expectSemi();
            m.done(IMPORT_STMT);
        }

        private void parseFromImport() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            parseImportPath();
            if (expect(IMPORT, "'import'")) {
                parseImportPath();
            }
            expectSemi();
            m.done(FROM_IMPORT_STMT);
        }

        private void parseImportPath() {
            PsiBuilder.Marker path = b.mark();
            if (parseImportSegment()) {
                while (at(DOT)) {
                    b.advanceLexer();
                    if (!parseImportSegment()) break;
                }
            }
            path.done(IMPORT_PATH);
        }

        private boolean parseImportSegment() {
            if (!at(IDENTIFIER)) {
                b.error("Identifier expected");
                return false;
            }
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            m.done(IMPORT_SEGMENT);
            return true;
        }

        // ---------------------------------------------------------------- definitions

        /**
         * Parses a definition (function, class, ...) or a class member if {@code member} is set.
         * Returns false (without consuming anything) if no definition starts here.
         */
        private boolean parseDefinition(boolean member) {
            PsiBuilder.Marker m = b.mark();
            boolean modifiers = false;
            while (member && at(MEMBER_MODIFIERS)) {
                b.advanceLexer();
                modifiers = true;
            }

            IElementType t = at();
            if (t == FUNCTION) {
                parseFunctionRest(m, false);
            }
            else if (t == NATIVE || t == ABSTRACT) {
                b.advanceLexer();
                if (at(CLASS)) parseClassRest(m);
                else if (at(FUNCTION)) parseFunctionRest(m, t == NATIVE);
                else if (member && t == NATIVE && at(CONSTRUCTOR)) parseConstructorRest(m, true);
                else {
                    b.error("'function' expected");
                    m.done(FUNCTION_DECL);
                }
            }
            else if (t == CLASS) {
                parseClassRest(m);
            }
            else if (t == ENUM) {
                parseEnumRest(m);
            }
            else if (t == NAMESPACE) {
                parseNamespaceRest(m);
            }
            else if (member && (t == VAR || t == CONST)) {
                parseVarDeclRest(m);
            }
            else if (member && t == CONSTRUCTOR) {
                parseConstructorRest(m, false);
            }
            else if (modifiers) {
                m.error("Member declaration expected");
            }
            else {
                m.drop();
                return false;
            }
            return true;
        }

        /** At 'function'. Native functions always declare their parameters: 'native function f(x, y = 1);' */
        private void parseFunctionRest(PsiBuilder.Marker m, boolean isNative) {
            b.advanceLexer();
            expect(IDENTIFIER, "Function name");
            if (at(LPAREN)) {
                parseParameterList(LPAREN, RPAREN, PARAMETER, PARAMETER_LIST);
                if (at(LBRACE)) parseBlock();
                else expectSemi();
            }
            else if (at(LBRACE)) {
                b.error("'(' expected");
                parseBlock();
            }
            else {
                // 'abstract function name;' (natives must declare their parameters)
                if (isNative) b.error("'(' expected");
                expectSemi();
            }
            m.done(FUNCTION_DECL);
        }

        private void parseParameterList(IElementType open, IElementType close, IElementType param, IElementType list) {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            while (!eof() && !at(close)) {
                if (!parseParameter(param)) break;
                if (!consume(COMMA)) break;
            }
            expect(close, "'" + close.getDebugName() + "'");
            m.done(list);
        }

        private boolean parseParameter(IElementType type) {
            PsiBuilder.Marker m = b.mark();
            consume(CONST);
            if (!at(IDENTIFIER)) {
                m.drop();
                b.error("Parameter name expected");
                return false;
            }
            b.advanceLexer();
            if (consume(EQ_ASSIGN)) {
                if (!parseExpression()) b.error("Expression expected");
            }
            m.done(type);
            return true;
        }

        /** At 'class'. */
        private void parseClassRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            expect(IDENTIFIER, "Class name");
            if (consume(COLON)) {
                if (!parseQualifiedReference()) b.error("Super class expected");
            }
            if (at(LBRACE)) parseClassBody();
            else b.error("'{' expected");
            m.done(CLASS_DECL);
        }

        private boolean parseQualifiedReference() {
            if (!at(IDENTIFIER)) return false;
            PsiBuilder.Marker ref = b.mark();
            b.advanceLexer();
            ref.done(REFERENCE_EXPR);
            while (at(DOT)) {
                ref = ref.precede();
                b.advanceLexer();
                expect(IDENTIFIER, "Identifier");
                ref.done(REFERENCE_EXPR);
            }
            return true;
        }

        private void parseClassBody() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            while (!eof() && !at(RBRACE)) {
                if (at(VISIBILITIES)) {
                    PsiBuilder.Marker label = b.mark();
                    b.advanceLexer();
                    expect(COLON, "':'");
                    label.done(VISIBILITY_LABEL);
                }
                else if (!parseDefinition(true)) {
                    errorAdvance("Class member expected");
                }
            }
            expect(RBRACE, "'}'");
            m.done(CLASS_BODY);
        }

        /** At 'constructor'. */
        /** At 'constructor'. A native constructor (only in the prelude) has no body: 'native constructor(x);' */
        private void parseConstructorRest(PsiBuilder.Marker m, boolean isNative) {
            b.advanceLexer();
            if (at(LPAREN)) parseParameterList(LPAREN, RPAREN, PARAMETER, PARAMETER_LIST);
            else b.error("'(' expected");
            if (at(COLON)) {
                PsiBuilder.Marker superCall = b.mark();
                b.advanceLexer();
                expect(SUPER, "'super'");
                if (at(LPAREN)) parseArgumentList();
                else b.error("'(' expected");
                superCall.done(SUPER_CONSTRUCTOR_CALL);
            }
            if (isNative) expectSemi();
            else if (at(LBRACE)) parseBlock();
            else b.error("'{' expected");
            m.done(CONSTRUCTOR_DECL);
        }

        /** At 'enum'. */
        private void parseEnumRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            expect(IDENTIFIER, "Enum name");
            if (at(LBRACE)) {
                PsiBuilder.Marker body = b.mark();
                b.advanceLexer();
                while (!eof() && !at(RBRACE)) {
                    if (at(IDENTIFIER)) {
                        PsiBuilder.Marker constant = b.mark();
                        b.advanceLexer();
                        constant.done(ENUM_CONSTANT);
                    }
                    else {
                        b.error("Enum constant expected");
                        break;
                    }
                    if (!consume(COMMA)) break;
                }
                expect(RBRACE, "'}'");
                body.done(ENUM_BODY);
            }
            else b.error("'{' expected");
            m.done(ENUM_DECL);
        }

        /** At 'namespace'. */
        private void parseNamespaceRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            expect(IDENTIFIER, "Namespace name");
            if (at(LBRACE)) {
                PsiBuilder.Marker body = b.mark();
                b.advanceLexer();
                while (!eof() && !at(RBRACE)) {
                    if (!parseDefinition(true)) errorAdvance("Namespace member expected");
                }
                expect(RBRACE, "'}'");
                body.done(NAMESPACE_BODY);
            }
            else b.error("'{' expected");
            m.done(NAMESPACE_DECL);
        }

        /** At 'var' or 'const'. */
        private void parseVarDeclRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            while (true) {
                if (!at(IDENTIFIER)) {
                    b.error("Variable name expected");
                    break;
                }
                PsiBuilder.Marker def = b.mark();
                b.advanceLexer();
                if (consume(EQ_ASSIGN)) {
                    if (!parseExpression()) b.error("Expression expected");
                }
                def.done(VAR_DEF);
                if (!consume(COMMA)) break;
            }
            expectSemi();
            m.done(VAR_DECL_STMT);
        }

        // ---------------------------------------------------------------- statements

        /** Parses a statement. Returns false (without consuming anything) if there is none. */
        boolean parseStatement() {
            IElementType t = at();
            if (t == null) return false;
            if (DEFINITION_START.contains(t)) return parseDefinition(false);

            PsiBuilder.Marker m = b.mark();
            if (t == SEMI) {
                b.advanceLexer();
                m.done(EMPTY_STMT);
            }
            else if (t == VAR || t == CONST) {
                parseVarDeclRest(m);
            }
            else if (t == IF) {
                b.advanceLexer();
                parseRequiredExpression();
                expect(THEN, "'then'");
                parseRequiredStatement();
                if (consume(ELSE)) parseRequiredStatement();
                m.done(IF_STMT);
            }
            else if (t == WHILE) {
                b.advanceLexer();
                parseRequiredExpression();
                expect(DO, "'do'");
                parseRequiredStatement();
                m.done(WHILE_STMT);
            }
            else if (t == DO) {
                b.advanceLexer();
                parseRequiredStatement();
                expect(WHILE, "'while'");
                parseRequiredExpression();
                expectSemi();
                m.done(DO_WHILE_STMT);
            }
            else if (t == FOR) {
                parseForRest(m);
            }
            else if (t == SWITCH) {
                parseSwitchRest(m);
            }
            else if (t == BREAK) {
                b.advanceLexer();
                expectSemi();
                m.done(BREAK_STMT);
            }
            else if (t == CONTINUE) {
                b.advanceLexer();
                expectSemi();
                m.done(CONTINUE_STMT);
            }
            else if (t == RETURN) {
                b.advanceLexer();
                if (!at(SEMI)) parseRequiredExpression();
                expectSemi();
                m.done(RETURN_STMT);
            }
            else if (t == THROW) {
                b.advanceLexer();
                parseRequiredExpression();
                expectSemi();
                m.done(THROW_STMT);
            }
            else if (t == TRY) {
                parseTryRest(m);
            }
            else if (t == USE) {
                b.advanceLexer();
                parseRequiredExpression();
                expectSemi();
                m.done(USE_STMT);
            }
            else if (t == FROM) {
                // from <expression> use a.b;
                b.advanceLexer();
                parseRequiredExpression();
                if (expect(USE, "'use'")) {
                    if (expect(IDENTIFIER, "Identifier")) {
                        while (at(DOT)) {
                            b.advanceLexer();
                            if (!expect(IDENTIFIER, "Identifier")) break;
                        }
                    }
                }
                expectSemi();
                m.done(USE_STMT);
            }
            else if (t == LBRACE) {
                m.drop();
                parseBlock();
            }
            else if (t == IMPORT) {
                m.drop();
                PsiBuilder.Marker err = b.mark();
                parseImport();
                err.error("Imports are only allowed at the beginning of a file");
            }
            else if (t == CONSTRUCTOR || t == STATIC || t == OVERRIDDEN) {
                m.drop();
                PsiBuilder.Marker err = b.mark();
                parseDefinition(true);
                err.error("Only allowed inside a class");
            }
            else if (parseExpression()) {
                expectSemi();
                m.done(EXPR_STMT);
            }
            else {
                m.drop();
                return false;
            }
            return true;
        }

        private void parseRequiredStatement() {
            if (eof()) {
                b.error("Statement expected");
                return;
            }
            if (at(RBRACE) || at(ELSE) || at(CATCH) || at(CASE) || at(DEFAULT)) {
                b.error("Statement expected");
                return;
            }
            if (!parseStatement()) {
                errorAdvance("Statement expected");
            }
        }

        private void parseForRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            if (at(VAR) || at(CONST)) {
                b.advanceLexer();
                PsiBuilder.Marker def = b.mark();
                if (expect(IDENTIFIER, "Variable name")) def.done(VAR_DEF);
                else def.drop();
                expect(IN, "'in'");
                parseRequiredExpression();
            }
            else if (at(IDENTIFIER) && b.lookAhead(1) == IN) {
                // 'for i in ...' declares the loop variable 'i' just like 'for var i in ...'
                PsiBuilder.Marker def = b.mark();
                b.advanceLexer();
                def.done(VAR_DEF);
                b.advanceLexer();
                parseRequiredExpression();
            }
            else {
                parseRequiredExpression();
                if (consume(IN)) parseRequiredExpression();
            }
            expect(DO, "'do'");
            parseRequiredStatement();
            m.done(FOR_STMT);
        }

        private void parseSwitchRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            parseRequiredExpression();
            expect(THEN, "'then'");
            if (at(LBRACE)) {
                PsiBuilder.Marker body = b.mark();
                b.advanceLexer();
                while (!eof() && !at(RBRACE)) {
                    PsiBuilder.Marker clause = b.mark();
                    if (consume(CASE)) {
                        parseRequiredExpression();
                        expect(DO, "'do'");
                        parseRequiredStatement();
                        clause.done(CASE_CLAUSE);
                    }
                    else if (consume(DEFAULT)) {
                        parseRequiredStatement();
                        clause.done(DEFAULT_CLAUSE);
                    }
                    else {
                        clause.drop();
                        errorAdvance("'case' or 'default' expected");
                    }
                }
                expect(RBRACE, "'}'");
                body.done(SWITCH_BODY);
            }
            else b.error("'{' expected");
            m.done(SWITCH_STMT);
        }

        private void parseTryRest(PsiBuilder.Marker m) {
            b.advanceLexer();
            parseRequiredStatement();
            if (expect(CATCH, "'catch'")) {
                if (!consume(VAR) && !consume(CONST)) b.error("'var' or 'const' expected");
                PsiBuilder.Marker def = b.mark();
                if (expect(IDENTIFIER, "Variable name")) def.done(VAR_DEF);
                else def.drop();
                expect(DO, "'do'");
                parseRequiredStatement();
            }
            m.done(TRY_STMT);
        }

        private void parseBlock() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            while (!eof() && !at(RBRACE)) {
                if (!parseStatement()) errorAdvance("Statement expected");
            }
            expect(RBRACE, "'}'");
            m.done(BLOCK);
        }

        // ---------------------------------------------------------------- expressions

        private void parseRequiredExpression() {
            if (!parseExpression()) b.error("Expression expected");
        }

        boolean parseExpression() {
            return parseBinary(0, true) != null;
        }

        private PsiBuilder.Marker parseBinary(int minPrecedence, boolean allowRange) {
            PsiBuilder.Marker lhs = parsePrefix(allowRange);
            if (lhs == null) return null;
            while (true) {
                Integer precedence = PRECEDENCE.get(at());
                if (precedence == null || precedence < minPrecedence) break;
                boolean assign = ASSIGN_OPERATORS.contains(at());
                PsiBuilder.Marker m = lhs.precede();
                b.advanceLexer();
                // assignments are right associative, everything else is left associative
                if (parseBinary(assign ? precedence : precedence + 1, allowRange) == null) {
                    b.error("Expression expected");
                }
                m.done(assign ? ASSIGN_EXPR : BINARY_EXPR);
                lhs = m;
            }
            return lhs;
        }

        private PsiBuilder.Marker parsePrefix(boolean allowRange) {
            if (at(PREFIX_OPERATORS)) {
                PsiBuilder.Marker m = b.mark();
                b.advanceLexer();
                if (parsePrefix(allowRange) == null) b.error("Expression expected");
                m.done(PREFIX_EXPR);
                return m;
            }
            return parsePostfix(allowRange);
        }

        private PsiBuilder.Marker parsePostfix(boolean allowRange) {
            PsiBuilder.Marker expr = parsePrimary();
            if (expr == null) return null;
            while (true) {
                if (at(LPAREN)) {
                    PsiBuilder.Marker m = expr.precede();
                    parseArgumentList();
                    m.done(CALL_EXPR);
                    expr = m;
                }
                else if (at(DOT)) {
                    PsiBuilder.Marker m = expr.precede();
                    b.advanceLexer();
                    expect(IDENTIFIER, "Identifier");
                    m.done(REFERENCE_EXPR);
                    expr = m;
                }
                else if (at(LBRACKET)) {
                    PsiBuilder.Marker m = expr.precede();
                    b.advanceLexer();
                    parseRequiredExpression();
                    expect(RBRACKET, "']'");
                    m.done(INDEX_EXPR);
                    expr = m;
                }
                else if (at(COLON) && allowRange) {
                    PsiBuilder.Marker m = expr.precede();
                    b.advanceLexer();
                    parseRequiredExpression();
                    m.done(RANGE_EXPR);
                    expr = m;
                }
                else break;
            }
            return expr;
        }

        private PsiBuilder.Marker parsePrimary() {
            IElementType t = at();
            if (t == null) return null;
            PsiBuilder.Marker m = b.mark();
            if (LITERALS.contains(t)) {
                b.advanceLexer();
                m.done(LITERAL_EXPR);
            }
            else if (t == IDENTIFIER) {
                b.advanceLexer();
                m.done(REFERENCE_EXPR);
            }
            else if (t == THIS) {
                b.advanceLexer();
                m.done(THIS_EXPR);
            }
            else if (t == SUPER) {
                b.advanceLexer();
                if (expect(DOT, "'.'")) expect(IDENTIFIER, "Identifier");
                m.done(SUPER_EXPR);
            }
            else if (t == FUNCTION) {
                b.advanceLexer();
                if (at(LBRACKET)) parseParameterList(LBRACKET, RBRACKET, CLOSURE, CLOSURE_LIST);
                if (at(LPAREN)) parseParameterList(LPAREN, RPAREN, PARAMETER, PARAMETER_LIST);
                else b.error("'(' expected");
                if (at(LBRACE)) parseBlock();
                else b.error("'{' expected");
                m.done(LAMBDA_EXPR);
            }
            else if (t == LBRACKET) {
                b.advanceLexer();
                while (!eof() && !at(RBRACKET)) {
                    if (!parseExpression()) {
                        b.error("Expression expected");
                        break;
                    }
                    if (!consume(COMMA)) break;
                }
                expect(RBRACKET, "']'");
                m.done(ARRAY_LITERAL);
            }
            else if (t == LBRACE) {
                b.advanceLexer();
                while (!eof() && !at(RBRACE)) {
                    PsiBuilder.Marker entry = b.mark();
                    if (parseBinary(0, false) == null) {
                        entry.drop();
                        b.error("Key expected");
                        break;
                    }
                    if (expect(COLON, "':'")) {
                        if (parseBinary(0, false) == null) b.error("Value expected");
                    }
                    entry.done(DICT_ENTRY);
                    if (!consume(COMMA)) break;
                }
                expect(RBRACE, "'}'");
                m.done(DICT_LITERAL);
            }
            else if (t == LPAREN) {
                b.advanceLexer();
                parseRequiredExpression();
                expect(RPAREN, "')'");
                m.done(PAREN_EXPR);
            }
            else {
                m.drop();
                return null;
            }
            return m;
        }

        private void parseArgumentList() {
            PsiBuilder.Marker m = b.mark();
            b.advanceLexer();
            while (!eof() && !at(RPAREN)) {
                if (at(IDENTIFIER) && b.lookAhead(1) == EQ_ASSIGN) {
                    PsiBuilder.Marker named = b.mark();
                    b.advanceLexer();
                    b.advanceLexer();
                    parseRequiredExpression();
                    named.done(NAMED_ARGUMENT);
                }
                else if (!parseExpression()) {
                    b.error("Argument expected");
                    break;
                }
                if (!consume(COMMA)) break;
            }
            expect(RPAREN, "')'");
            m.done(ARGUMENT_LIST);
        }
    }
}
