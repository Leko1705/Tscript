package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.parser.TscriptElementTypes;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

public class TscriptEnumDeclaration extends TscriptNamedElementImpl implements TscriptTypeDeclaration {

    public TscriptEnumDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    public @NotNull List<TscriptEnumConstant> getConstants() {
        var body = (TscriptPsiElement) findChildByType(TscriptElementTypes.ENUM_BODY);
        return body == null ? List.of() : body.childrenOfType(TscriptEnumConstant.class);
    }

    @Override
    public @NotNull List<TscriptNamedElement> getMembers() {
        return new ArrayList<>(getConstants());
    }

    @Override
    public String getKindName() {
        return "enum";
    }

    @Override
    public Icon getElementIcon() {
        return TscriptIcons.ENUM;
    }
}
