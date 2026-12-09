package com.tscript.intellij.structure;

import com.intellij.ide.projectView.PresentationData;
import com.intellij.ide.structureView.StructureViewTreeElement;
import com.intellij.ide.util.treeView.smartTree.SortableTreeElement;
import com.intellij.ide.util.treeView.smartTree.TreeElement;
import com.intellij.navigation.ItemPresentation;
import com.intellij.psi.NavigatablePsiElement;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.lang.TscriptIcons;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class TscriptStructureViewElement implements StructureViewTreeElement, SortableTreeElement {

    private final PsiElement element;

    public TscriptStructureViewElement(@NotNull PsiElement element) {
        this.element = element;
    }

    @Override
    public Object getValue() {
        return element;
    }

    @Override
    public void navigate(boolean requestFocus) {
        if (element instanceof NavigatablePsiElement navigatable) navigatable.navigate(requestFocus);
    }

    @Override
    public boolean canNavigate() {
        return element instanceof NavigatablePsiElement navigatable && navigatable.canNavigate();
    }

    @Override
    public boolean canNavigateToSource() {
        return element instanceof NavigatablePsiElement navigatable && navigatable.canNavigateToSource();
    }

    @Override
    public @NotNull String getAlphaSortKey() {
        if (element instanceof TscriptConstructorDeclaration) return "";
        String name = element instanceof TscriptNamedElement named ? named.getName() : null;
        return name == null ? "" : name;
    }

    @Override
    public @NotNull ItemPresentation getPresentation() {
        if (element instanceof TscriptFile file) {
            return new PresentationData(file.getName(), file.getModuleName(), TscriptIcons.FILE, null);
        }
        if (element instanceof TscriptConstructorDeclaration constructor) {
            return new PresentationData("constructor(" + TscriptPsiUtil.parameterText(constructor.getParameters()) + ")",
                    null, TscriptIcons.CONSTRUCTOR, null);
        }
        if (element instanceof TscriptNamedElementImpl named) {
            String text = TscriptPsiUtil.getPresentableText(named);
            TscriptVisibility visibility = TscriptMember.getVisibility(named);
            String location = null;
            if (visibility != null && visibility != TscriptVisibility.PUBLIC) location = visibility.keyword();
            if (TscriptMember.getContainingType(named) instanceof TscriptClassDeclaration && TscriptMember.isStatic(named)) {
                location = location == null ? "static" : location + " static";
            }
            return new PresentationData(text, location, named.getElementIcon(), null);
        }
        return new PresentationData(element.getText(), null, null, null);
    }

    @Override
    public TreeElement @NotNull [] getChildren() {
        List<TreeElement> children = new ArrayList<>();
        if (element instanceof TscriptFile file) {
            TscriptModuleDeclaration module = file.getModuleDeclaration();
            for (TscriptNamedElement declaration : file.getDeclarations()) {
                children.add(new TscriptStructureViewElement(declaration));
            }
            if (module != null && children.isEmpty()) children.add(new TscriptStructureViewElement(module));
        }
        else if (element instanceof TscriptClassDeclaration cls) {
            TscriptConstructorDeclaration constructor = cls.getConstructor();
            if (constructor != null) children.add(new TscriptStructureViewElement(constructor));
            for (TscriptNamedElement member : cls.getMembers()) {
                children.add(new TscriptStructureViewElement(member));
            }
        }
        else if (element instanceof TscriptTypeDeclaration type) {
            for (TscriptNamedElement member : type.getMembers()) {
                children.add(new TscriptStructureViewElement(member));
            }
        }
        return children.toArray(TreeElement.EMPTY_ARRAY);
    }
}
