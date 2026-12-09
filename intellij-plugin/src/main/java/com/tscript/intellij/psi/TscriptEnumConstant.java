package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.tscript.intellij.lang.TscriptIcons;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

public class TscriptEnumConstant extends TscriptNamedElementImpl {

    public TscriptEnumConstant(@NotNull ASTNode node) {
        super(node);
    }

    @Override
    public String getKindName() {
        return "enum constant";
    }

    @Override
    public Icon getElementIcon() {
        return TscriptIcons.CONSTANT;
    }
}
