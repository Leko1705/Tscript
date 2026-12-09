package com.tscript.intellij.structure;

import com.intellij.ide.structureView.StructureViewModel;
import com.intellij.ide.structureView.StructureViewModelBase;
import com.intellij.ide.structureView.StructureViewTreeElement;
import com.intellij.ide.util.treeView.smartTree.Sorter;
import com.intellij.openapi.editor.Editor;
import com.intellij.psi.PsiFile;
import com.tscript.intellij.psi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TscriptStructureViewModel extends StructureViewModelBase implements StructureViewModel.ElementInfoProvider {

    public TscriptStructureViewModel(@NotNull PsiFile file, @Nullable Editor editor) {
        super(file, editor, new TscriptStructureViewElement(file));
        withSorters(Sorter.ALPHA_SORTER);
        withSuitableClasses(TscriptFunctionDeclaration.class, TscriptClassDeclaration.class, TscriptEnumDeclaration.class,
                TscriptNamespaceDeclaration.class, TscriptVariable.class, TscriptEnumConstant.class,
                TscriptConstructorDeclaration.class, TscriptModuleDeclaration.class);
    }

    @Override
    public boolean isAlwaysShowsPlus(StructureViewTreeElement element) {
        return false;
    }

    @Override
    public boolean isAlwaysLeaf(StructureViewTreeElement element) {
        Object value = element.getValue();
        return value instanceof TscriptVariable || value instanceof TscriptEnumConstant
                || value instanceof TscriptFunctionDeclaration || value instanceof TscriptConstructorDeclaration;
    }
}
