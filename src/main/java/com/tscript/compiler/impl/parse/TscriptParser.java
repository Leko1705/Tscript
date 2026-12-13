package com.tscript.compiler.impl.parse;

import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;
import com.tscript.compiler.impl.utils.*;
import com.tscript.compiler.impl.utils.TCTree.*;
import com.tscript.compiler.source.tree.*;

import java.io.InputStream;
import java.util.*;

import static com.tscript.compiler.impl.parse.TscriptTokenType.*;

public class TscriptParser implements Parser {

    public static TscriptParser getDefaultSetup(InputStream in){
        return getDefaultSetup(in, null);
    }

    /** @param file the file if it is not the compiled file itself (an included file), else null */
    public static TscriptParser getDefaultSetup(InputStream in, String file){
        UnicodeReader reader = new UnicodeReader(in);
        TscriptScanner lexer = new TscriptScanner(reader);
        lexer.setFile(file);
        return new TscriptParser(lexer);
    }


    private final Lexer<TscriptTokenType> lexer;
    private final TreeMaker F = new TreeMaker();

    public TscriptParser(Lexer<TscriptTokenType> lexer) {
        this.lexer = lexer;
    }

    private void error(String msg, Token<TscriptTokenType> token) {
        throw new CompileException(msg, token.getLocation(), Phase.PARSING);
    }

    private TCExpressionTree unwrap(TCExpressionTree exp, Token<TscriptTokenType> token) {
        if (exp == null)
            error("expression expected", token);
        return exp;
    }

    /** The error for a {@code module} declaration. */
    public static final String MODULE_DECLARATION_REMOVED = "module declarations were removed: a module is named after its path in the "
            + "source directory (src/games/tetris.tscript is the module games.tetris); remove this line";

    @Override
    public TCRootTree parseProgram() {
        List<TCDefinitionTree> definitions = new ArrayList<>();
        List<TCStatementTree> statements = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.peek();
        String moduleName = null;

        if (token.hasTag(MODULE)){
            // a module is named after its location: src/games/tetris.tscript is games.tetris
            error(MODULE_DECLARATION_REMOVED, token);
        }

        List<? extends TCTree> imports = parseImports();
        List<TCRootTree.Include> includes = parseIncludes();

        token = lexer.peek();
        while (!token.hasTag(EOF)) {
            parseStatementInto(statements, definitions);
            token = lexer.peek();
        }

        TCRootTree root = F.RootTree(null, moduleName, imports, definitions, statements);
        root.includes = includes;
        return root;
    }

    /** Parses the {@code include "file";} directives, which follow the module declaration and the imports. */
    private List<TCRootTree.Include> parseIncludes(){
        List<TCRootTree.Include> includes = new ArrayList<>();
        while (lexer.peek().hasTag(INCLUDE)) {
            Token<TscriptTokenType> include = lexer.consume();
            Token<TscriptTokenType> file = lexer.consume();
            if (!file.hasTag(STRING))
                error("file name expected after 'include', e.g. include \"utils.tscript\";", file);
            parseEOS();
            includes.add(new TCRootTree.Include(file.getLexeme(), include.getLocation()));
        }
        return includes;
    }

    private List<? extends TCTree> parseImports(){
        List<TCTree> imports = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.peek();
        while (token.hasTag(IMPORT, FROM)){

            if (token.hasTag(IMPORT))
                imports.add(parseImport());
            else
                imports.addAll(parseFromImport());

            token = lexer.peek();
        }

        return imports;
    }

    private TCDefinitionTree parseDefinition() {
        Token<TscriptTokenType> token = lexer.peek();

        if (token.hasTag(FUNCTION)) {
            return parseFunctionDef();
        }
        else if (token.hasTag(NATIVE)) {
            Token<TscriptTokenType> nativeToken = lexer.consume();
            if (lexer.peek().hasTag(CLASS))
                return parseClass(Modifier.NATIVE);
            return parseNativeFunction(nativeToken.getLocation(), Modifier.NATIVE);
        }
        else if (token.hasTag(CLASS)) {
            return parseClass();
        }
        else if (token.hasTag(ENUM)){
            return parseEnum();
        }
        else if (token.hasTag(ABSTRACT)) {
            lexer.consume();
            token = lexer.peek();
            if (token.hasTag(CLASS)) {
                return parseClass(Modifier.ABSTRACT);
            }
            else if (token.hasTag(FUNCTION)){
                return parseFunctionDef(Modifier.ABSTRACT);
            }
        }
        else if (token.hasTag(NAMESPACE)) {
            return parseNamespace();
        }

        return null;
    }

    private TCNamespaceTree parseNamespace(Modifier... modifiers) {
        Location location = lexer.consume().getLocation();
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        String name = token.getLexeme();

        List<TCTree> definitions = new ArrayList<>();

        token = lexer.consume();
        if (!token.hasTag(CURVED_OPEN))
            error("missing '{'", token);

        token = lexer.peek();

        if (!token.hasTag(CURVED_CLOSED)) {
            do {
                TCTree def = parseDefinition();
                if (def == null) {
                    if (token.hasTag(VAR)){
                        def = parseVarDec(Modifier.STATIC);
                    }
                    else if (token.hasTag(CONST)){
                        def = parseVarDec(Modifier.STATIC, Modifier.CONSTANT);
                    }
                    else if (token.hasTag(CURVED_CLOSED) || token.hasTag(EOF)) {
                        break;
                    }
                    else {
                        // as in the reference implementation, a namespace can contain statements;
                        // they run (in order with the initializers) when the namespace is initialized
                        // (the further names of 'use a, b;' belong to the namespace, not to a block)
                        def = parseStatementOfList();
                        if (def == null) {
                            token = lexer.peek();
                            continue;
                        }
                        definitions.add(def);
                        definitions.addAll(pendingStatements);
                        pendingStatements.clear();
                        token = lexer.peek();
                        continue;
                    }
                }
                definitions.add(def);
                token = lexer.peek();
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(CURVED_CLOSED))
            error("missing '}'", token);

        return F.NamespaceTree(location, F.ModifiersTree(location, Set.of(modifiers)), name, definitions, new ArrayList<>());
    }

    private TCClassTree parseClass(Modifier... modifiers){
        Location location = lexer.consume().getLocation();
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        String name = token.getLexeme();
        List<String> superName = null;

        token = lexer.peek();
        if (token.hasTag(COLON)){
            lexer.consume();
            superName = parseAccessChain();
        }
        return parseClassBody(location, Set.of(modifiers), name, superName);
    }

    private TCClassTree parseClassBody(Location location, Set<Modifier> classModifiers,
                                     String className, List<String> superName){

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(CURVED_OPEN))
            error("missing '{'", token);


        TCConstructorTree constructor = null;
        Modifier visibility = null;
        boolean isStatic = false;
        boolean isOverridden = false;
        boolean isOperator = false;
        List<TCTree> members = new ArrayList<>();
        TCTree defTree = null;


        token = lexer.peek();
        if (!token.hasTag(CURVED_CLOSED, EOF)) {
            do {
                if (visibility == null || isVisibility(token.getTag())) {
                    visibility = parseVisibility();
                    token = lexer.peek();
                    continue;
                }
                else if (token.hasTag(STATIC)){
                    if (isOverridden) {
                        error("static functions can not be overridden", token);
                        continue;
                    }
                    isStatic = true;
                    lexer.consume();
                    token = lexer.peek();
                    continue;
                }
                else if (token.hasTag(OPERATOR)){
                    isOperator = true;
                    lexer.consume();
                    Token<TscriptTokenType> next = lexer.peek();
                    if (!next.hasTag(FUNCTION, NATIVE, ABSTRACT))
                        error("'operator' is only allowed for functions", next);
                    token = next;
                    continue;
                }
                else if (token.hasTag(OVERRIDDEN)){
                    if (isStatic) {
                        error("static functions can not be overridden", token);
                        continue;
                    }
                    isOverridden = true;
                    lexer.consume();
                    token = lexer.peek();
                    continue;
                }

                else if (token.hasTag(VAR)) {
                    if (isStatic) defTree = parseVarDec(visibility, Modifier.STATIC);
                    else defTree = parseVarDec(visibility);
                }
                else if (token.hasTag(CONST)) {
                    if (isStatic) defTree = parseVarDec(visibility, Modifier.CONSTANT, Modifier.STATIC);
                    else defTree = parseVarDec(visibility, Modifier.CONSTANT);
                }
                else if (token.hasTag(FUNCTION)) {
                    if (isOverridden) defTree = parseFunctionDef(visibility, Modifier.OVERRIDDEN);
                    else if (isStatic) defTree = parseFunctionDef(visibility, Modifier.STATIC);
                    else defTree = parseFunctionDef(visibility);
                }
                else if (token.hasTag(CLASS)){
                    // as in the reference implementation, a nested class belongs to the class
                    // (A.B), not to its instances
                    defTree = parseClass(visibility, Modifier.STATIC);
                }
                else if (token.hasTag(ENUM)){
                    defTree = parseEnum(visibility, Modifier.STATIC);
                }
                else if (token.hasTag(NAMESPACE)){
                    defTree = parseNamespace(visibility, Modifier.STATIC);
                }
                else if (token.hasTag(NATIVE)){
                    Token<TscriptTokenType> nativeToken = lexer.consume();
                    if (lexer.peek().hasTag(CONSTRUCTOR)) {
                        if (constructor != null)
                            error("can not have multiple constructors in class", lexer.peek());
                        if (isStatic)
                            error("constructor can not be static", lexer.peek());
                        constructor = parseNativeConstructor(nativeToken.getLocation(), visibility);
                        defTree = constructor;
                    }
                    else if (lexer.peek().hasTag(VAR, CONST)) {
                        boolean isConst = lexer.peek().hasTag(CONST);
                        if (isStatic)
                            error("native fields can not be static", lexer.peek());
                        if (isConst) defTree = parseVarDec(visibility, Modifier.NATIVE, Modifier.CONSTANT);
                        else defTree = parseVarDec(visibility, Modifier.NATIVE);
                    }
                    else if (isOverridden) defTree = parseNativeFunction(nativeToken.getLocation(), visibility, Modifier.NATIVE, Modifier.OVERRIDDEN);
                    else if (isStatic) defTree = parseNativeFunction(nativeToken.getLocation(), visibility, Modifier.NATIVE, Modifier.STATIC);
                    else defTree = parseNativeFunction(nativeToken.getLocation(), visibility, Modifier.NATIVE);
                }
                else if (token.hasTag(ABSTRACT)){
                    if (isOverridden) defTree = parseDeclaredFunction(visibility, Modifier.ABSTRACT, Modifier.OVERRIDDEN);
                    else if (isStatic) defTree = parseDeclaredFunction(visibility, Modifier.ABSTRACT, Modifier.STATIC);
                    else defTree = parseDeclaredFunction(visibility, Modifier.ABSTRACT);
                }
                else if (token.hasTag(CONSTRUCTOR)){

                    if (constructor != null)
                        error("can not have multiple constructors in class", token);
                    else
                        constructor = parseConstructor(visibility);

                    if (isStatic){
                        error("constructor can not be static", token);
                    }

                    defTree = constructor;
                }
                else {
                    error("class member definition expected", token);
                }

                if (isOperator && defTree != null) {
                    if (defTree instanceof TCFunctionTree function)
                        defTree = withOperatorModifier(function);
                    else
                        error("'operator' is only allowed for functions", token);
                }

                members.add(defTree);

                if (defTree != null) {
                    isStatic = false;
                    isOverridden = false;
                    isOperator = false;
                }
                defTree = null;

                token = lexer.peek();

            } while (!token.hasTag(CURVED_CLOSED, EOF));
        }

        if (!token.hasTag(CURVED_CLOSED))
            error("missing '}'", token);

        lexer.consume();
        return F.ClassTree(location, F.ModifiersTree(location, classModifiers), className, superName, members);
    }

    /**
     * compiles to: <pre>
     *     {@code
     *     class EnumName {
     *         public:
     *         static const
     *              ENUM1 = EnumName("ENUM1"),
     *              ENUM2 = EnumName("ENUM2");
     *
 *         private:
     *         var name;
     *         constructor(n){
     *             name = n;
     *         }
     *         operator function __str__(){
     *             return name;
     *         }
     *     }
     *     }
     * </pre>
     * @param modifiers additional modifiers for this enum
     * @return the class tree for this enum
     */
    private TCClassTree parseEnum(Modifier... modifiers){
        Location location = lexer.consume().getLocation();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);
        String name = token.getLexeme();

        token = lexer.consume();
        if (!token.hasTag(CURVED_OPEN))
            error("missing '{'", token);

        List<TCVarDefTree> enums = new ArrayList<>();

        token = lexer.consume();
        if (!token.hasTag(CURVED_CLOSED, EOF)) {
            do {

                if (!token.hasTag(IDENTIFIER))
                    error("identifier expected", token);

                enums.add(F.VarDefTree(
                        token.getLocation(),
                        token.getLexeme(),
                        F.CallTree(
                                token.getLocation(),
                                F.ThisTree(token.getLocation()),
                                List.of(F.ArgumentTree(
                                        token.getLocation(),
                                        null,
                                        F.StringTree(token.getLocation(), token.getLexeme())))
                        )));

                token = lexer.consume();
                if (token.hasTag(CURVED_CLOSED, EOF)) {
                    break;
                }

                if (!token.hasTag(COMMA))
                    error("missing '}'", token);

                token = lexer.consume();
            } while (true);
        }

        if (!token.hasTag(CURVED_CLOSED))
            error("missing '}'", token);

        TCVarDefsTree enumList = F.VarDefsTree(
                location,
                F.ModifiersTree(location, Set.of(Modifier.PUBLIC, Modifier.STATIC, Modifier.CONSTANT)),
                enums
        );

        TCConstructorTree constructor = F.ConstructorTree(
                location,
                F.ModifiersTree(location, Set.of(Modifier.PRIVATE)),
                List.of(F.ParameterTree(location, "n", F.ModifiersTree(location, Set.of()), null)),
                List.of(),
                F.BlockTree(location, List.of(
                        F.ExpressionStatementTree(location,
                                F.AssignTree(
                                        location,
                                        F.VariableTree(location, "name"),
                                        F.VariableTree(location, "n")))
                ))
        );

        TCVarDefsTree nameField = F.VarDefsTree(
                location,
                F.ModifiersTree(location, Set.of(Modifier.PRIVATE)),
                List.of(
                        F.VarDefTree(location, "name", null)
                ));

        TCFunctionTree toString = F.FunctionTree(
                location,
                F.ModifiersTree(location, Set.of(Modifier.PUBLIC, Modifier.OPERATOR)),
                "__str__",
                List.of(),
                F.BlockTree(location, List.of(
                        F.ReturnTree(location, F.VariableTree(location, "name"))))
        );

        return F.ClassTree(location,
                F.ModifiersTree(location, Set.of(modifiers)),
                name,
                null,
                List.of(nameField, constructor, enumList, toString));
    }

    private TCConstructorTree parseConstructor(Modifier... modifiers){
        Location location = lexer.consume().getLocation();

        List<TCParameterTree> parameters = new ArrayList<>();
        List<TCArgumentTree> superArgs = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(PARENTHESES_OPEN))
            error("missing '('", token);

        token = lexer.peek();
        if (!token.hasTag(PARENTHESES_CLOSED, EOF)){
            do {
                TCParameterTree param = parseParam();
                parameters.add(param);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(PARENTHESES_CLOSED))
            error("missing ')'", token);

        token = lexer.peek();

        boolean explicitSuperCall = token.hasTag(COLON);
        if (token.hasTag(COLON)){
            lexer.consume();
            token = lexer.consume();
            if (!token.hasTag(SUPER))
                error("missing keyword 'super'", token);
            token = lexer.consume();
            if (!token.hasTag(PARENTHESES_OPEN))
                error("missing '('", token);

            token = lexer.peek();

            if (!token.hasTag(PARENTHESES_CLOSED)){
                do {
                    TCArgumentTree arg = parseArgument();
                    superArgs.add(arg);

                    token = lexer.peek();
                    if (token.hasTag(COMMA)){
                        lexer.consume();
                        continue;
                    }

                    break;
                } while (true);
            }

            token = lexer.consume();
            if (token.hasTag(EOF)|| !token.hasTag(PARENTHESES_CLOSED))
                error("missing ')'", token);
        }

        TCBlockTree body = parseBlock();

        TCConstructorTree constructor = F.ConstructorTree(location, F.ModifiersTree(location, Set.of(modifiers)), parameters, superArgs, body);
        constructor.explicitSuperCall = explicitSuperCall;
        return constructor;
    }

    private boolean isVisibility(TscriptTokenType type){
        return type == PUBLIC
                || type == PRIVATE
                || type == PROTECTED;
    }

    private Modifier parseVisibility(){
        Token<TscriptTokenType> token = lexer.consume();
        TscriptTokenType visibility = token.getTag();
        if (!isVisibility(visibility))
            error("missing visibility", token);

        token = lexer.consume();
        if (!token.hasTag(COLON))
            error("missing ':'", token);

        return switch (visibility){
            case PUBLIC -> Modifier.PUBLIC;
            case PRIVATE -> Modifier.PRIVATE;
            case PROTECTED -> Modifier.PROTECTED;
            default -> throw new AssertionError();
        };
    }

    private TCFunctionTree parseFunctionDef(Modifier... modifiers){

        Location location = lexer.consume().getLocation();
        Token<TscriptTokenType> token = lexer.consume();

        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        String name = token.getLexeme();

        List<TCParameterTree> parameters = new ArrayList<>();

        token = lexer.consume();
        if (!token.hasTag(PARENTHESES_OPEN))
            error("missing '('", token);

        token = lexer.peek();
        if (!token.hasTag(PARENTHESES_CLOSED, EOF)){
            do {
                TCParameterTree param = parseParam();
                parameters.add(param);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(PARENTHESES_CLOSED))
            error("missing ')'", token);

        TypeHint returnHint = parseOptionalTypeHint();
        TCBlockTree body = parseBlock();

        TCReturnTree returnNode = F.ReturnTree(location, F.NullTree(location));
        List<TCStatementTree> statements = new ArrayList<>(body.statements);
        statements.add(returnNode);
        body = F.BlockTree(body.getLocation(), statements);

        TCFunctionTree function = F.FunctionTree(location, F.ModifiersTree(location, Set.of(modifiers)), name, parameters, body);
        function.returnHint = returnHint;
        return function;
    }

    private TCFunctionTree parseDeclaredFunction(Modifier... modifiers){
        Location location = lexer.consume().getLocation();
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(FUNCTION))
            error("keyword 'function' expected", token);

        token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        String name = token.getLexeme();
        parseEOS();

        return F.FunctionTree(location, F.ModifiersTree(location, Set.of(modifiers)), name, List.of(), null);
    }

    /**
     * Parses {@code function name(parameters);} after the {@code native} keyword.
     * Native functions are implemented by the runtime, but their parameters and
     * default values are always declared in Tscript.
     */
    private TCFunctionTree parseNativeFunction(Location location, Modifier... modifiers){
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(FUNCTION))
            error("keyword 'function' expected", token);

        token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        String name = token.getLexeme();
        List<TCParameterTree> parameters = parseParameterList();
        TypeHint returnHint = parseOptionalTypeHint();
        parseEOS();

        TCFunctionTree function = F.FunctionTree(location, F.ModifiersTree(location, Set.of(modifiers)), name, parameters, null);
        function.returnHint = returnHint;
        return function;
    }

    /**
     * Parses {@code constructor(parameters);} after the {@code native} keyword
     * (only allowed in native classes).
     */
    private TCConstructorTree parseNativeConstructor(Location location, Modifier visibility){
        lexer.consume(); // constructor
        List<TCParameterTree> parameters = parseParameterList();
        parseEOS();
        Set<Modifier> modifiers = visibility == null ? Set.of(Modifier.NATIVE) : Set.of(visibility, Modifier.NATIVE);
        return F.ConstructorTree(location, F.ModifiersTree(location, modifiers), parameters, List.of(), null);
    }

    private List<TCParameterTree> parseParameterList(){
        List<TCParameterTree> parameters = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(PARENTHESES_OPEN))
            error("missing '('", token);

        token = lexer.peek();
        if (!token.hasTag(PARENTHESES_CLOSED, EOF)){
            do {
                parameters.add(parseParam());

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(PARENTHESES_CLOSED))
            error("missing ')'", token);

        return parameters;
    }

    private TCParameterTree parseParam(){
        Set<Modifier> modifiers = new HashSet<>();

        Token<TscriptTokenType> token = lexer.consume();
        if (token.hasTag(CONST)){
            modifiers.add(Modifier.CONSTANT);
            token = lexer.consume();
        }
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        Location location = token.getLocation();
        String name = token.getLexeme();
        TCExpressionTree initializer = null;

        TypeHint typeHint = parseOptionalTypeHint();

        token = lexer.peek();
        if (token.hasTag(EQ_ASSIGN)){
            token = lexer.consume();
            initializer = unwrap(parseExpression(), token);
        }

        TCParameterTree parameter = F.ParameterTree(location, name, F.ModifiersTree(location, modifiers), initializer);
        parameter.typeHint = typeHint;
        return parameter;
    }

    private TCFunctionTree withOperatorModifier(TCFunctionTree function){
        Set<Modifier> modifiers = new HashSet<>(function.modifiers.flags);
        modifiers.add(Modifier.OPERATOR);
        TCFunctionTree result = F.FunctionTree(function.location,
                F.ModifiersTree(function.modifiers.location, modifiers), function.name, function.parameters, function.body);
        result.returnHint = function.returnHint;
        return result;
    }

    /**
     * Parses {@code : Type | other.Type} if the next token is a colon.
     * @return the type hint or null
     */
    private TypeHint parseOptionalTypeHint(){
        if (!lexer.peek().hasTag(COLON)) return null;
        Location location = lexer.consume().getLocation();
        List<List<String>> alternatives = new ArrayList<>();
        do {
            Token<TscriptTokenType> token = lexer.peek();
            if (token.hasTag(NULL)) {
                lexer.consume();
                alternatives.add(List.of("Null"));
            }
            else if (token.hasTag(IDENTIFIER)) {
                alternatives.add(parseAccessChain());
            }
            else {
                error("type name expected", token);
            }
            if (!lexer.peek().hasTag(BAR)) break;
            lexer.consume();
        } while (true);
        return new TypeHint(location, alternatives);
    }

    /**
     * Statements that were parsed together with the last statement, e.g. the further
     * names of {@code use a, b;}. They follow the last statement in the same scope.
     */
    private final Deque<TCStatementTree> pendingStatements = new ArrayDeque<>();

    /**
     * Parses a statement where only a single statement is allowed (e.g. the body of an if):
     * pending statements are put into a block together with the statement.
     */
    @Override
    public TCStatementTree parseStatement() {
        TCStatementTree stmt = parseStatementOfList();
        if (pendingStatements.isEmpty()) return stmt;
        List<TCStatementTree> statements = new ArrayList<>();
        statements.add(stmt);
        statements.addAll(pendingStatements);
        pendingStatements.clear();
        return F.BlockTree(stmt.getLocation(), statements);
    }

    /** Parses statements of a statement list (a block or the top level) and adds them to the given list. */
    private void parseStatementInto(List<TCStatementTree> statements, List<TCDefinitionTree> definitions) {
        TCStatementTree stmt = parseStatementOfList();
        List<TCStatementTree> parsed = new ArrayList<>();
        if (stmt != null) parsed.add(stmt);
        parsed.addAll(pendingStatements);
        pendingStatements.clear();
        for (TCStatementTree s : parsed) {
            if (definitions != null && s instanceof TCDefinitionTree def) definitions.add(def);
            else statements.add(s);
        }
    }

    private TCStatementTree parseStatementOfList() {
        TCDefinitionTree candidate = parseDefinition();
        if (candidate != null) return candidate;

        Token<TscriptTokenType> token = lexer.peek();

        if (token.hasTag(SEMI)){
            lexer.consume();
            return null;
        }

        else if (token.hasTag(VAR)){
            return parseVarDec();
        }
        else if (token.hasTag(CONST)){
            return parseVarDec(Modifier.CONSTANT);
        }
        else if (token.hasTag(IF)){
            return parseIfElse();
        }
        else if (token.hasTag(SWITCH)){
            return parseSwitchCase();
        }
        else if (token.hasTag(WHILE)){
            return parseWhileDo();
        }
        else if (token.hasTag(DO)){
            return parseDoWhile();
        }
        else if (token.hasTag(FOR)){
            return parseForLoop();
        }
        else if (token.hasTag(INCLUDE)){
            error("'include' must be placed before all other declarations and statements of a file (after 'module' and imports)", token);
        }
        else if (token.hasTag(OPERATOR)){
            error("operator functions are only allowed in classes", token);
        }
        else if (token.hasTag(EXPORT)){
            error("'" + token.getLexeme() + "' is a reserved keyword", token);
        }
        else if (token.hasTag(BREAK)){
            TCBreakTree breakTree = F.BreakTree(lexer.consume().getLocation());
            parseEOS();
            return breakTree;
        }
        else if (token.hasTag(CONTINUE)){
            TCContinueTree continueTree = F.ContinueTree(lexer.consume().getLocation());
            parseEOS();
            return continueTree;
        }
        else if (token.hasTag(RETURN)){
            return parseReturn();
        }
        else if (token.hasTag(CURVED_OPEN)){
            return parseBlock();
        }
        else if (token.hasTag(THROW)){
            return parseThrow();
        }
        else if (token.hasTag(TRY)){
            return parseTryCatch();
        }
        else if (token.hasTag(USE, FROM)) {
            return parseUseDirective();
        }
        else {
            TCExpressionTree exp = parseExpression();
            if (exp == null)
                error("not a statement", token);
            else {
                parseEOS();
                return F.ExpressionStatementTree(exp.getLocation(), exp);
            }
        }


        return null;
    }

    private TCVarDefsTree parseVarDec(Modifier... modifiers){

        List<TCVarDefTree> varDefs = new ArrayList<>();
        Location location = lexer.peek().getLocation();

        do {
            lexer.consume();
            Token<TscriptTokenType> ident = lexer.consume();
            if (!ident.hasTag(IDENTIFIER))
                error("identifier expected", ident);

            Location varLocation = ident.getLocation();
            String name = ident.getLexeme();
            TCExpressionTree initializer = null;
            TypeHint typeHint = parseOptionalTypeHint();

            Token<TscriptTokenType> next = lexer.peek();
            if (!next.hasTag(SEMI) && !next.hasTag(COMMA)) {
                next = lexer.consume();
                if (!next.hasTag(EQ_ASSIGN))
                    error("'=' expected", next);
                initializer = unwrap(parseExpression(), next);
            }

            TCVarDefTree varDefTree = F.VarDefTree(varLocation, name, initializer);
            varDefTree.typeHint = typeHint;
            varDefs.add(varDefTree);

        } while (lexer.peek().hasTag(COMMA));

        parseEOS();

        return F.VarDefsTree(location, F.ModifiersTree(location, Set.of(modifiers)), varDefs);
    }

    private TCIfElseTree parseIfElse(){
        Location location = lexer.consume().getLocation();

        TCExpressionTree condition = unwrap(parseExpression(), lexer.peek());

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(THEN))
            error("missing keyword 'then'", token);

        TCStatementTree ifBody = parseStatement();
        TCStatementTree elseBody = null;

        if (lexer.peek().hasTag(ELSE)){
            lexer.consume();
            elseBody = parseStatement();
        }

        return F.IfElseTree(location, condition, ifBody, elseBody);
    }

    private TCDoWhileTree parseDoWhile(){
        Location location = lexer.consume().getLocation();

        TCStatementTree body = parseStatement();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(WHILE))
            error("missing keyword 'while'", token);

        TCExpressionTree condition = unwrap(parseExpression(), lexer.peek());
        parseEOS();
        return F.DoWhileTree(location, body, condition);
    }

    private TCWhileDoTree parseWhileDo(){
        Location location = lexer.consume().getLocation();

        TCExpressionTree condition = unwrap(parseExpression(), lexer.peek());

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(DO))
            error("missing keyword 'do'", token);

        TCStatementTree body = parseStatement();

        return F.WhileDoTree(location, condition, body);
    }

    private static boolean isIn(Token<TscriptTokenType> token){
        return token.hasTag(IDENTIFIER) && "in".equals(token.getLexeme());
    }

    private int forLoopCounter = 0;

    /**
     * Parses the for loops
     * <pre>
     * for var x in iterable do ...   # declares the loop variable x
     * for x in iterable do ...       # assigns to the existing variable x
     * for iterable do ...            # without loop variable
     * </pre>
     * The second form is translated to {@code for var <hidden> in iterable do { x = <hidden>; ... }}.
     */
    private TCStatementTree parseForLoop(){
        Token<TscriptTokenType> loopToken = lexer.peek();
        final Location location = loopToken.getLocation();

        lexer.consume();
        Token<TscriptTokenType> token = lexer.peek();

        TCVarDefTree runVar;
        TCExpressionTree iterable;
        TCVariableTree assigned = null;

        if (token.hasTag(VAR)){
            lexer.consume();
            token = lexer.consume();
            if (!token.hasTag(IDENTIFIER))
                error("identifier expected", token);
            runVar = F.VarDefTree(token.getLocation(), token.getLexeme(), null);
            token = lexer.consume();
            if (!isIn(token))
                error("keyword 'in' expected", token);
            iterable = unwrap(parseExpression(), lexer.peek());
        }
        else {
            Token<TscriptTokenType> next = lexer.consume();
            if (next.hasTag(IDENTIFIER) && isIn(lexer.peek())) {
                // for x in iterable do
                lexer.consume();
                assigned = F.VariableTree(next.getLocation(), next.getLexeme());
                iterable = unwrap(parseExpression(), lexer.peek());
                runVar = F.VarDefTree(next.getLocation(), "for$" + next.getLexeme() + "$" + (forLoopCounter++), null);
            }
            else {
                lexer.pushBack(next);
                runVar = null;
                iterable = unwrap(parseExpression(), token);
            }
        }

        token = lexer.consume();
        if (!token.hasTag(DO))
            error("missing keyword 'do'", token);

        TCStatementTree body = parseStatement();

        if (assigned != null) {
            Location varLocation = assigned.getLocation();
            TCExpressionTree assign = F.AssignTree(varLocation, assigned,
                    F.VariableTree(varLocation, runVar.getName()));
            List<TCStatementTree> statements = new ArrayList<>();
            statements.add(F.ExpressionStatementTree(varLocation, assign));
            if (body != null) statements.add(body);
            body = F.BlockTree(body != null ? body.getLocation() : varLocation, statements);
        }

        return F.ForLoopTree(location, runVar, iterable, body);
    }

    private TCReturnTree parseReturn(){
        Location location = lexer.consume().getLocation();
        TCExpressionTree returned;

        if (lexer.peek().hasTag(SEMI)){
            returned = F.NullTree(lexer.consume().getLocation());
        }
       else {
           returned = unwrap(parseExpression(), lexer.peek());
           parseEOS();
        }

        return F.ReturnTree(location, returned);
    }

    private TCThrowTree parseThrow(){
        Token<TscriptTokenType> token = lexer.consume();
        TCExpressionTree thrown = unwrap(parseExpression(), token);
        parseEOS();
        return F.ThrowTree(token.getLocation(), thrown);
    }

    private TCTryCatchTree parseTryCatch(){
        Location location = lexer.consume().getLocation();

        TCStatementTree tryBody = parseStatement();
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(CATCH))
            error("missing keyword 'catch'", token);
        token = lexer.consume();
        if (!token.hasTag(VAR, CONST))
            error("missing keyword 'var' or 'const'", token);

        token = lexer.consume();
        if (!token.hasTag(IDENTIFIER))
            error("identifier expected", token);

        TCVarDefTree exVarDef = F.VarDefTree(token.getLocation(), token.getLexeme(), null);

        token = lexer.consume();
        if (!token.hasTag(DO))
            error("missing keyword 'do'", token);

        TCStatementTree catchBody = parseStatement();

        return F.TryCatchTree(location, tryBody, exVarDef, catchBody);
    }

    /**
     * Parses a use directive as in the reference implementation:
     * <pre>
     * use a.b, c.d as e, namespace f;
     * from x use b, d as e, namespace f;
     * </pre>
     * {@code use a.b} makes {@code a.b} accessible as {@code b}, {@code as} gives it another name,
     * and {@code namespace f} makes all members of {@code f} accessible.
     * Every name becomes a use tree; all but the first are returned with {@link #pendingStatements}.
     */
    private TCUseTree parseUseDirective() {
        Token<TscriptTokenType> first = lexer.consume();
        TCExpressionTree from = null;
        if (first.hasTag(FROM)) {
            from = unwrap(parseExpression(), lexer.peek());
            checkUsedName(from, first);
            Token<TscriptTokenType> token = lexer.consume();
            if (!token.hasTag(USE))
                error("missing keyword 'use'", token);
        }

        List<TCUseTree> uses = new ArrayList<>();
        while (true) {
            Token<TscriptTokenType> token = lexer.peek();
            boolean namespace = token.hasTag(NAMESPACE);
            if (namespace) lexer.consume();

            Token<TscriptTokenType> start = lexer.peek();
            TCExpressionTree used = unwrap(parsePrimaryExpression(false), start);
            checkUsedName(used, start);
            String name = lastName(used);
            if (from != null) used = rebase(used, from);

            token = lexer.peek();
            if (token.hasTag(IDENTIFIER) && "as".equals(token.getLexeme())) {
                lexer.consume();
                if (namespace)
                    error("a namespace can not be renamed with 'as'", token);
                token = lexer.consume();
                if (!token.hasTag(IDENTIFIER))
                    error("identifier expected after 'as'", token);
                name = token.getLexeme();
            }

            uses.add(F.UseTree(start.getLocation(), used, namespace ? null : name));

            token = lexer.peek();
            if (token.hasTag(COMMA)) {
                lexer.consume();
                continue;
            }
            parseEOS();
            break;
        }

        for (int i = 1; i < uses.size(); i++) {
            uses.get(i).group = uses.get(0);
            pendingStatements.add(uses.get(i));
        }
        return uses.get(0);
    }

    private void checkUsedName(TCExpressionTree expression, Token<TscriptTokenType> token) {
        TCExpressionTree e = expression;
        while (e instanceof TCMemberAccessTree access) e = access.expression;
        if (!(e instanceof TCVariableTree))
            error("name expected in use directive (e.g. 'use a.b;')", token);
    }

    private static String lastName(TCExpressionTree expression) {
        if (expression instanceof TCMemberAccessTree access) return access.memberName;
        return ((TCVariableTree) expression).name;
    }

    /** Puts the name chain {@code a.b} below {@code from}: {@code from.a.b}. */
    private TCExpressionTree rebase(TCExpressionTree expression, TCExpressionTree from) {
        if (expression instanceof TCMemberAccessTree access)
            return F.MemberAccessTree(access.getLocation(), rebase(access.expression, from), access.memberName);
        TCVariableTree variable = (TCVariableTree) expression;
        return F.MemberAccessTree(variable.getLocation(), from, variable.name);
    }

    private TCImportTree parseImport(){
        Location location = lexer.consume().getLocation();
        List<String> accessChain = parseAccessChain();
        parseEOS();
        return F.ImportTree(location, accessChain);
    }

    /**
     * Parses {@code from a.b import c, d.e;}: one from-import tree per imported name.
     */
    private List<TCFromImportTree> parseFromImport(){
        Location location = lexer.consume().getLocation();
        List<String> fromAccessChain = parseAccessChain();
        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(IMPORT))
            error("missing keyword 'import'", token);
        List<TCFromImportTree> imports = new ArrayList<>();
        while (true) {
            Location nameLocation = lexer.peek().getLocation();
            List<String> importAccessChain = parseAccessChain();
            imports.add(F.FromImportTree(imports.isEmpty() ? location : nameLocation, fromAccessChain, importAccessChain));
            if (!lexer.peek().hasTag(COMMA)) break;
            lexer.consume();
        }
        parseEOS();
        return imports;
    }

    private List<String> parseAccessChain(){
        List<String> accessChain = new ArrayList<>();
        Token<TscriptTokenType> token;

        do {
            token = lexer.consume();
            if (!token.hasTag(IDENTIFIER))
                error("identifier expected", token);
            accessChain.add(token.getLexeme());

            token = lexer.peek();

            if (token.hasTag(DOT)) {
                lexer.consume();
                continue;
            }

            break;
        }
        while (true);

        return accessChain;
    }

    private TCSwitchTree parseSwitchCase(){
        Location location = lexer.consume().getLocation();

        TCExpressionTree expr = parseExpression();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(THEN))
            error("missing keyword 'then'", token);

        token = lexer.consume();
        if (!token.hasTag(CURVED_OPEN))
            error("missing '{'", token);

        List<TCCaseTree> cases = new ArrayList<>();
        TCStatementTree defaultCase = null;

        while (lexer.peek().hasTag(CASE, DEFAULT)){
            token = lexer.consume();
            Location caseLocation = token.getLocation();

            if (token.hasTag(CASE)) {
                TCExpressionTree caseExpr = parseExpression();

                token = lexer.consume();
                if (!token.hasTag(DO))
                    error("missing keyword 'do'", token);

                TCStatementTree caseBody = parseStatement();
                cases.add(F.CaseTree(caseLocation, caseExpr, caseBody, true));
            }
            else { // is default
                if (defaultCase != null) {
                    error("can not define multiple default cases", token);
                }
                defaultCase = parseStatement();
            }
        }

        token = lexer.consume();
        if (!token.hasTag(CURVED_CLOSED))
            error("missing '}'", token);

        return F.SwitchTree(location, expr, cases, defaultCase);
    }

    private TCBlockTree parseBlock(){
        Location location = lexer.peek().getLocation();
        List<TCStatementTree> statements = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.consume();
        if (!token.hasTag(CURVED_OPEN))
            error("missing '{'", token);

        token = lexer.peek();
        while (!token.hasTag(SEMI, CURVED_CLOSED, EOF)) {
            parseStatementInto(statements, null);
            token = lexer.peek();
        }

        if (token.hasTag(EOF))
            error("missing '}'", token);

        lexer.consume();

        return F.BlockTree(location, statements);
    }

    @Override
    public TCExpressionTree parseExpression() {
        return parseExpression(0, true);
    }

    /**
     * Parses an expression whose binary operators all have at least the given precedence
     * (precedence climbing, see {@link TscriptPrecedenceCalculator}).
     * @param allowRange whether the range operator ':' may be used on this level
     *                   (not allowed for the keys of dictionaries, {@code {key: value}})
     * @return the expression or null if there is none
     */
    private TCExpressionTree parseExpression(int minPrecedence, boolean allowRange){
        TCExpressionTree lhs = parseUnaryExpression(allowRange);
        if (lhs == null) return null;
        return parseBinaryRest(lhs, minPrecedence, allowRange);
    }

    private TCExpressionTree parseBinaryRest(TCExpressionTree lhs, int minPrecedence, boolean allowRange){
        Token<TscriptTokenType> lookahead = lexer.peek();
        while (isBinaryOperator(lookahead)
                && precedenceOf(lookahead) >= minPrecedence
                && (allowRange || !lookahead.hasTag(COLON))) {
            final Token<TscriptTokenType> op = lexer.consume();
            int precedence = precedenceOf(op);
            int rhsPrecedence = TscriptPrecedenceCalculator.isRightAssociative(op) ? precedence : precedence + 1;
            TCExpressionTree rhs = unwrap(parseExpression(rhsPrecedence, allowRange), op);
            lhs = TscriptPrecedenceCalculator.apply(F, op, lhs, rhs);
            lookahead = lexer.peek();
        }
        return lhs;
    }

    /**
     * Parses the unary operators, which bind weaker than some binary operators:
     * {@code -2^2 == -(2^2)} and {@code not a == b} is {@code not (a == b)}.
     */
    private TCExpressionTree parseUnaryExpression(boolean allowRange){
        Token<TscriptTokenType> token = lexer.peek();
        if (token.hasTag(PLUS, MINUS)) {
            lexer.consume();
            TCExpressionTree operand = unwrap(parseExpression(TscriptPrecedenceCalculator.POW, allowRange), token);
            return F.SignTree(token.getLocation(), token.hasTag(MINUS), operand);
        }
        if (token.hasTag(NOT)) {
            lexer.consume();
            TCExpressionTree operand = unwrap(parseExpression(TscriptPrecedenceCalculator.COMPARISON, allowRange), token);
            return F.NotTree(token.getLocation(), operand);
        }
        return parsePrimaryExpression(allowRange);
    }

    private boolean isBinaryOperator(Token<TscriptTokenType> token){
        return TscriptPrecedenceCalculator.isBinaryOperator(token);
    }

    private int precedenceOf(Token<TscriptTokenType> token){
        return TscriptPrecedenceCalculator.calculate(token);
    }

    private TCExpressionTree parsePrimaryExpression(boolean allowRange){
        TCExpressionTree expNode = null;

        Token<TscriptTokenType> token = lexer.peek();

        if (token.hasTag(INTEGER)) {
            expNode = F.IntegerTree(lexer.consume().getLocation(), Integer.parseInt(token.getLexeme()));
        }
        else if (token.hasTag(FLOAT)) {
            expNode = F.FloatTree(lexer.consume().getLocation(), Double.parseDouble(token.getLexeme()));
        }
        else if (token.hasTag(STRING)){
            expNode = F.StringTree(lexer.consume().getLocation(), token.getLexeme());
        }
        else if (token.hasTag(NULL)){
            expNode = F.NullTree(lexer.consume().getLocation());
        }
        else if (token.hasTag(TRUE, FALSE)){
            expNode = F.BooleanTree(lexer.consume().getLocation(), Boolean.parseBoolean(token.getLexeme()));
        }
        else if (token.hasTag(IDENTIFIER)){
            expNode = F.VariableTree(lexer.consume().getLocation(), token.getLexeme());
        }
        else if (token.hasTag(THIS)){
            expNode = F.ThisTree(lexer.consume().getLocation());
        }
        else if (token.hasTag(FUNCTION)){
            expNode = parseLambda();
        }
        else if (token.hasTag(BRACKET_OPEN)){
            expNode = parseArray();
        }
        else if (token.hasTag(CURVED_OPEN)){
            expNode = parseDictionary();
        }
        else if (token.hasTag(SUPER)){
            lexer.consume();
            Token<TscriptTokenType> memberToken = lexer.peek();
            if (!memberToken.hasTag(DOT))
                error("missing '.'", memberToken);
            lexer.consume();
            memberToken = lexer.peek();
            if (!memberToken.hasTag(IDENTIFIER))
                error("identifier expected", memberToken);
            expNode = F.SuperTree(token.getLocation(), memberToken.getLexeme());
            lexer.consume();
        }
        else if (token.hasTag(TYPEOF)){
            lexer.consume();
            expNode = F.GetTypeTree(token.getLocation(), unwrap(parsePrimaryExpression(true), token));
        }
        else if (token.hasTag(PARENTHESES_OPEN)){
            lexer.consume();
            expNode = parseExpression();
            if (expNode == null)
                error("expression expected", token);
            token = lexer.consume();
            if (!token.hasTag(PARENTHESES_CLOSED))
                error("missing ')'", token);
        }


        while (expNode != null) {
            token = lexer.peek();

            if (token.hasTag(PARENTHESES_OPEN)) {
                expNode = parseFunctionCall(expNode);
                continue;
            }

            else if (token.hasTag(DOT)){
                lexer.consume();
                token = lexer.consume();
                if (!token.hasTag(IDENTIFIER))
                    error("identifier expected", token);
                expNode = F.MemberAccessTree(token.getLocation(), expNode, token.getLexeme());
                continue;
            }

            else if (token.hasTag(BRACKET_OPEN)) {
                lexer.consume();
                TCExpressionTree key = unwrap(parseExpression(), token);
                expNode = F.ContainerAccessTree(token.getLocation(), expNode, key);
                token = lexer.consume();
                if (!token.hasTag(BRACKET_CLOSED))
                    error("missing ']'", token);
                continue;
            }

            break;
        }

        return expNode;
    }

    private TCLambdaTree parseLambda() {
        Location location = lexer.consume().getLocation();

        List<TCClosureTree> closures = new ArrayList<>();
        List<TCParameterTree> parameters = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.consume();

        if (token.hasTag(BRACKET_OPEN)) {
            token = lexer.peek();
            if (!token.hasTag(BRACKET_CLOSED, EOF)) {
                do {
                    TCParameterTree param = parseParam();
                    TCExpressionTree init = param.defaultValue;
                    if (init == null){
                        init = F.VariableTree(param.location, param.name);
                    }
                    closures.add(F.ClosureTree(param.getLocation(), param.getName(), init));

                    token = lexer.peek();
                    if (token.hasTag(COMMA)) {
                        lexer.consume();
                        continue;
                    }

                    break;
                } while (true);
            }
            lexer.consume();
            if (token.hasTag(EOF) || !token.hasTag(BRACKET_CLOSED))
                error("missing ']'", token);
            token = lexer.consume();
        }

        if (!token.hasTag(PARENTHESES_OPEN))
            error("missing '('", token);

        token = lexer.peek();
        if (!token.hasTag(PARENTHESES_CLOSED, EOF)){
            do {
                TCParameterTree param = parseParam();
                parameters.add(param);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(PARENTHESES_CLOSED))
            error("missing ')'", token);

        TypeHint returnHint = parseOptionalTypeHint();
        TCBlockTree block = parseBlock();

        TCReturnTree returnNode = F.ReturnTree(location, F.NullTree(location));

        List<TCStatementTree> statements = new ArrayList<>(block.statements);
        statements.add(returnNode);

        TCLambdaTree lambda = F.LambdaTree(location, closures, parameters, F.BlockTree(block.getLocation(), statements));
        lambda.returnHint = returnHint;
        return lambda;
    }

    private TCArrayTree parseArray() {
        Location location = lexer.consume().getLocation();
        List<TCExpressionTree> content = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.peek();

        if (!token.hasTag(BRACKET_CLOSED)){
            do {
                token = lexer.peek();

                TCExpressionTree arg = unwrap(parseExpression(), token);
                content.add(arg);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    // a trailing comma is allowed: [1, 2, ]
                    if (lexer.peek().hasTag(BRACKET_CLOSED)) break;
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(BRACKET_CLOSED))
            error("missing ']'", token);

        return F.ArrayTree(location, content);
    }

    private TCDictionaryTree parseDictionary() {
        Location location = lexer.consume().getLocation();
        List<TCExpressionTree> keys = new ArrayList<>();
        List<TCExpressionTree> values = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.peek();

        if (!token.hasTag(CURVED_CLOSED)){
            do {
                token = lexer.peek();

                // the key may not contain a range on its top level: ':' separates key and value
                TCExpressionTree key = unwrap(parseExpression(0, false), token);
                token = lexer.consume();
                if (!token.hasTag(COLON))
                    error("missing ':'", token);

                TCExpressionTree value = unwrap(parseExpression(), token);

                keys.add(key);
                values.add(value);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    // a trailing comma is allowed: {"a": 1, }
                    if (lexer.peek().hasTag(CURVED_CLOSED)) break;
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF) || !token.hasTag(CURVED_CLOSED))
            error("missing '}'", token);

        return F.DictionaryTree(location, keys, values);
    }

    private TCCallTree parseFunctionCall(TCExpressionTree called){
        Location location = lexer.consume().getLocation();

        List<TCArgumentTree> arguments = new ArrayList<>();

        Token<TscriptTokenType> token = lexer.peek();

        if (!token.hasTag(PARENTHESES_CLOSED)){
            do {

                TCArgumentTree arg = parseArgument();
                arguments.add(arg);

                token = lexer.peek();
                if (token.hasTag(COMMA)){
                    lexer.consume();
                    continue;
                }

                break;
            } while (true);
        }

        token = lexer.consume();
        if (token.hasTag(EOF)|| !token.hasTag(PARENTHESES_CLOSED))
            error("missing ')'", token);

        return F.CallTree(location, called, arguments);
    }

    private TCArgumentTree parseArgument(){
        String ref = null;
        Token<TscriptTokenType> token = lexer.peek();

        if (token.hasTag(IDENTIFIER))
        {
            Token<TscriptTokenType> dummy = lexer.consume();
            token = lexer.peek();
            if (token.hasTag(EQ_ASSIGN)) {
                ref = dummy.getLexeme();
                lexer.consume();
                token = lexer.peek();
            }
            else {
                lexer.pushBack(dummy);
                token = dummy;
            }
        }

        TCExpressionTree exp = unwrap(parseExpression(), token);
        return F.ArgumentTree(exp.getLocation(), ref, exp);
    }

    private void parseEOS(){
        Token<TscriptTokenType> token = lexer.peek();
        if (!token.hasTag(SEMI))
            error("missing ';'", token);
        else
            lexer.consume();
    }

}
