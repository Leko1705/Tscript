package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

public class TscriptNamespaceDeclaration extends TscriptNamedElementImpl implements TscriptTypeDeclaration {

    public TscriptNamespaceDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public @NotNull List<TscriptNamedElement> getMembers() {
        List<TscriptNamedElement> result = new ArrayList<>();
        var body = findChildByType(TscriptElementTypes.NAMESPACE_BODY);
        if (body != null) {
            for (var child = body.getFirstChild(); child != null; child = child.getNextSibling()) {
                TscriptPsiUtil.collectDeclarations(child, result);
            }
        }
        return result;
    }

    @Override
    public String getKindName() {
        return "namespace";
    }

    @Override
    public Icon getElementIcon() {
        return TscriptIcons.NAMESPACE;
    }
}
