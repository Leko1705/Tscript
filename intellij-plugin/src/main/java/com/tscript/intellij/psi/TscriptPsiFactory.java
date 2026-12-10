package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.IElementType;
import org.jetbrains.annotations.NotNull;

import static com.tscript.intellij.parser.TscriptElementTypes.*;

/** Creates PSI elements for AST nodes. */
public final class TscriptPsiFactory {

    private TscriptPsiFactory() {
    }

    public static @NotNull PsiElement createElement(@NotNull ASTNode node) {
        IElementType type = node.getElementType();
        if (type == MODULE_DECL) return new TscriptModuleDeclaration(node);
        if (type == IMPORT_STMT || type == FROM_IMPORT_STMT) return new TscriptImportStatement(node);
        if (type == IMPORT_SEGMENT) return new TscriptImportSegment(node);
        if (type == FUNCTION_DECL) return new TscriptFunctionDeclaration(node);
        if (type == CLASS_DECL) return new TscriptClassDeclaration(node);
        if (type == ENUM_DECL) return new TscriptEnumDeclaration(node);
        if (type == ENUM_CONSTANT) return new TscriptEnumConstant(node);
        if (type == NAMESPACE_DECL) return new TscriptNamespaceDeclaration(node);
        if (type == CONSTRUCTOR_DECL) return new TscriptConstructorDeclaration(node);
        if (type == VAR_DEF) return new TscriptVariable(node);
        if (type == PARAMETER_LIST || type == CLOSURE_LIST) return new TscriptParameterList(node);
        if (type == PARAMETER || type == CLOSURE) return new TscriptParameter(node);
        if (type == BLOCK) return new TscriptBlock(node);
        if (type == LAMBDA_EXPR) return new TscriptLambdaExpression(node);
        if (type == REFERENCE_EXPR) return new TscriptReferenceExpression(node);
        if (type == SUPER_EXPR) return new TscriptSuperExpression(node);
        if (type == SUPER_CONSTRUCTOR_CALL) return new TscriptSuperConstructorCall(node);
        if (type == CALL_EXPR) return new TscriptCallExpression(node);
        if (type == ARGUMENT_LIST) return new TscriptArgumentList(node);
        if (type == NAMED_ARGUMENT) return new TscriptNamedArgument(node);
        if (type == USE_ITEM) return new TscriptUseItem(node);
        if (type == INCLUDE_STMT) return new TscriptIncludeStatement(node);
        if (type == TYPE_HINT) return new TscriptTypeHint(node);
        return new TscriptPsiElement(node);
    }
}
