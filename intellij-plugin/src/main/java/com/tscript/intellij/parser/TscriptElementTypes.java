package com.tscript.intellij.parser;

import com.intellij.psi.tree.IElementType;
import com.intellij.psi.tree.IFileElementType;
import com.intellij.psi.tree.TokenSet;
import com.tscript.intellij.lang.TscriptLanguage;

public interface TscriptElementTypes {

    IFileElementType FILE = new IFileElementType("TSCRIPT_FILE", TscriptLanguage.INSTANCE);

    // module and imports
    IElementType MODULE_DECL = new TscriptElementType("MODULE_DECL");
    IElementType IMPORT_STMT = new TscriptElementType("IMPORT_STMT");
    IElementType FROM_IMPORT_STMT = new TscriptElementType("FROM_IMPORT_STMT");
    IElementType IMPORT_PATH = new TscriptElementType("IMPORT_PATH");
    IElementType IMPORT_SEGMENT = new TscriptElementType("IMPORT_SEGMENT");

    // declarations
    IElementType FUNCTION_DECL = new TscriptElementType("FUNCTION_DECL");
    IElementType CLASS_DECL = new TscriptElementType("CLASS_DECL");
    IElementType CLASS_BODY = new TscriptElementType("CLASS_BODY");
    IElementType VISIBILITY_LABEL = new TscriptElementType("VISIBILITY_LABEL");
    IElementType CONSTRUCTOR_DECL = new TscriptElementType("CONSTRUCTOR_DECL");
    IElementType SUPER_CONSTRUCTOR_CALL = new TscriptElementType("SUPER_CONSTRUCTOR_CALL");
    IElementType ENUM_DECL = new TscriptElementType("ENUM_DECL");
    IElementType ENUM_BODY = new TscriptElementType("ENUM_BODY");
    IElementType ENUM_CONSTANT = new TscriptElementType("ENUM_CONSTANT");
    IElementType NAMESPACE_DECL = new TscriptElementType("NAMESPACE_DECL");
    IElementType NAMESPACE_BODY = new TscriptElementType("NAMESPACE_BODY");
    IElementType VAR_DECL_STMT = new TscriptElementType("VAR_DECL_STMT");
    IElementType VAR_DEF = new TscriptElementType("VAR_DEF");
    IElementType PARAMETER_LIST = new TscriptElementType("PARAMETER_LIST");
    IElementType PARAMETER = new TscriptElementType("PARAMETER");
    IElementType CLOSURE_LIST = new TscriptElementType("CLOSURE_LIST");
    IElementType CLOSURE = new TscriptElementType("CLOSURE");
    /** A type hint ': Integer | Null' of a parameter, variable or function result. */
    IElementType TYPE_HINT = new TscriptElementType("TYPE_HINT");

    // statements
    IElementType BLOCK = new TscriptElementType("BLOCK");
    IElementType EMPTY_STMT = new TscriptElementType("EMPTY_STMT");
    IElementType EXPR_STMT = new TscriptElementType("EXPR_STMT");
    IElementType IF_STMT = new TscriptElementType("IF_STMT");
    IElementType WHILE_STMT = new TscriptElementType("WHILE_STMT");
    IElementType DO_WHILE_STMT = new TscriptElementType("DO_WHILE_STMT");
    IElementType FOR_STMT = new TscriptElementType("FOR_STMT");
    IElementType SWITCH_STMT = new TscriptElementType("SWITCH_STMT");
    IElementType SWITCH_BODY = new TscriptElementType("SWITCH_BODY");
    IElementType CASE_CLAUSE = new TscriptElementType("CASE_CLAUSE");
    IElementType DEFAULT_CLAUSE = new TscriptElementType("DEFAULT_CLAUSE");
    IElementType BREAK_STMT = new TscriptElementType("BREAK_STMT");
    IElementType CONTINUE_STMT = new TscriptElementType("CONTINUE_STMT");
    IElementType RETURN_STMT = new TscriptElementType("RETURN_STMT");
    IElementType THROW_STMT = new TscriptElementType("THROW_STMT");
    IElementType TRY_STMT = new TscriptElementType("TRY_STMT");
    IElementType USE_STMT = new TscriptElementType("USE_STMT");
    /** One name of a use directive: {@code a.b}, {@code a.b as c} or {@code namespace a}. */
    IElementType USE_ITEM = new TscriptElementType("USE_ITEM");
    IElementType INCLUDE_STMT = new TscriptElementType("INCLUDE_STMT");

    // expressions
    IElementType REFERENCE_EXPR = new TscriptElementType("REFERENCE_EXPR");
    IElementType CALL_EXPR = new TscriptElementType("CALL_EXPR");
    IElementType ARGUMENT_LIST = new TscriptElementType("ARGUMENT_LIST");
    IElementType NAMED_ARGUMENT = new TscriptElementType("NAMED_ARGUMENT");
    IElementType INDEX_EXPR = new TscriptElementType("INDEX_EXPR");
    IElementType RANGE_EXPR = new TscriptElementType("RANGE_EXPR");
    IElementType BINARY_EXPR = new TscriptElementType("BINARY_EXPR");
    IElementType ASSIGN_EXPR = new TscriptElementType("ASSIGN_EXPR");
    IElementType PREFIX_EXPR = new TscriptElementType("PREFIX_EXPR");
    IElementType PAREN_EXPR = new TscriptElementType("PAREN_EXPR");
    IElementType LITERAL_EXPR = new TscriptElementType("LITERAL_EXPR");
    IElementType ARRAY_LITERAL = new TscriptElementType("ARRAY_LITERAL");
    IElementType DICT_LITERAL = new TscriptElementType("DICT_LITERAL");
    IElementType DICT_ENTRY = new TscriptElementType("DICT_ENTRY");
    IElementType THIS_EXPR = new TscriptElementType("THIS_EXPR");
    IElementType SUPER_EXPR = new TscriptElementType("SUPER_EXPR");
    IElementType LAMBDA_EXPR = new TscriptElementType("LAMBDA_EXPR");

    TokenSet DECLARATIONS = TokenSet.create(FUNCTION_DECL, CLASS_DECL, ENUM_DECL, NAMESPACE_DECL);

    TokenSet LOOPS = TokenSet.create(WHILE_STMT, DO_WHILE_STMT, FOR_STMT);

    TokenSet STATEMENTS = TokenSet.create(
            FUNCTION_DECL, CLASS_DECL, ENUM_DECL, NAMESPACE_DECL, VAR_DECL_STMT, CONSTRUCTOR_DECL,
            IMPORT_STMT, FROM_IMPORT_STMT, MODULE_DECL, INCLUDE_STMT,
            BLOCK, EMPTY_STMT, EXPR_STMT, IF_STMT, WHILE_STMT, DO_WHILE_STMT, FOR_STMT, SWITCH_STMT,
            BREAK_STMT, CONTINUE_STMT, RETURN_STMT, THROW_STMT, TRY_STMT, USE_STMT);

    TokenSet EXPRESSIONS = TokenSet.create(
            REFERENCE_EXPR, CALL_EXPR, INDEX_EXPR, RANGE_EXPR, BINARY_EXPR, ASSIGN_EXPR, PREFIX_EXPR, PAREN_EXPR,
            LITERAL_EXPR, ARRAY_LITERAL, DICT_LITERAL, THIS_EXPR, SUPER_EXPR, LAMBDA_EXPR);
}
