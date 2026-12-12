package com.tscript.intellij.psi;

import com.intellij.lang.ASTNode;
import com.intellij.psi.PsiElement;
import com.intellij.psi.search.SearchScope;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.IncorrectOperationException;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

/** {@code module a.b;} */
public class TscriptModuleDeclaration extends TscriptNamedElementImpl {

    public TscriptModuleDeclaration(@NotNull ASTNode node) {
        super(node);
    }

    public @NotNull List<PsiElement> getNameSegments() {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement child = getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNode().getElementType() == TscriptTokenTypes.IDENTIFIER) result.add(child);
        }
        return result;
    }

    @Override
    public @Nullable PsiElement getNameIdentifier() {
        List<PsiElement> segments = getNameSegments();
        return segments.isEmpty() ? null : segments.get(segments.size() - 1);
    }

    @Override
    public @Nullable String getName() {
        List<PsiElement> segments = getNameSegments();
        if (segments.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (PsiElement segment : segments) {
            if (!sb.isEmpty()) sb.append('.');
            sb.append(segment.getText());
        }
        return sb.toString();
    }

    @Override
    public PsiElement setName(@NotNull String name) throws IncorrectOperationException {
        PsiElement id = getNameIdentifier();
        if (id == null) throw new IncorrectOperationException("Module has no name");
        // renaming replaces the last segment of the module name
        String last = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : name;
        id.replace(TscriptElementFactory.createIdentifier(getProject(), last));
        return this;
    }

    @Override
    public boolean isLocal() {
        return false;
    }

    @Override
    public @NotNull SearchScope getUseScope() {
        return GlobalSearchScope.allScope(getProject());
    }

    @Override
    public String getKindName() {
        return "module";
    }

    @Override
    public Icon getElementIcon() {
        return TscriptIcons.moduleIcon(getContainingFile());
    }
}
