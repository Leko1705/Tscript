package com.tscript.intellij.markers;

import com.intellij.codeInsight.daemon.LineMarkerInfo;
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor;
import com.intellij.codeInsight.navigation.NavigationGutterIconBuilder;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.editor.markup.GutterIconRenderer;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiNameIdentifierOwner;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.psi.TscriptClassDeclaration;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;
import com.tscript.intellij.psi.TscriptMember;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.Collection;
import java.util.List;

/**
 * Gutter icons for inheritance: classes that have sub classes, methods that override a method
 * of a super class and methods that are overridden in sub classes. Click to navigate.
 */
public class TscriptInheritanceLineMarkerProvider extends LineMarkerProviderDescriptor {

    @Override
    public @NotNull String getName() {
        return "Tscript inheritance";
    }

    @Override
    public @NotNull Icon getIcon() {
        return AllIcons.Gutter.OverridingMethod;
    }

    @Override
    public @Nullable LineMarkerInfo<?> getLineMarkerInfo(@NotNull PsiElement element) {
        return null; // needs searches: see collectSlowLineMarkers
    }

    @Override
    public void collectSlowLineMarkers(@NotNull List<? extends PsiElement> elements, @NotNull Collection<? super LineMarkerInfo<?>> result) {
        for (PsiElement element : elements) {
            ProgressManager.checkCanceled();
            if (element.getNode().getElementType() != TscriptTokenTypes.IDENTIFIER) continue;
            PsiElement parent = element.getParent();
            if (!(parent instanceof PsiNameIdentifierOwner owner) || owner.getNameIdentifier() != element) continue;

            if (parent instanceof TscriptClassDeclaration cls) {
                List<TscriptClassDeclaration> subclasses = TscriptInheritanceUtil.findAllSubclasses(cls);
                if (!subclasses.isEmpty()) {
                    result.add(marker(element, cls.isAbstract() ? AllIcons.Gutter.ImplementedMethod : AllIcons.Gutter.OverridenMethod,
                            subclasses, "Is subclassed by " + names(subclasses), "Subclasses of " + cls.getName()));
                }
            }
            else if (parent instanceof TscriptFunctionDeclaration function && TscriptInheritanceUtil.isOverridable(function)) {
                TscriptFunctionDeclaration superMethod = TscriptInheritanceUtil.findSuperMethod(function);
                if (superMethod != null) {
                    TscriptClassDeclaration superClass = TscriptMember.getContainingClass(superMethod);
                    String in = superClass == null ? "" : " in '" + superClass.getName() + "'";
                    result.add(superMethod.isAbstract()
                            ? marker(element, AllIcons.Gutter.ImplementingMethod, List.of(superMethod), "Implements method" + in, "Super method")
                            : marker(element, AllIcons.Gutter.OverridingMethod, List.of(superMethod), "Overrides method" + in, "Super method"));
                }
                List<TscriptFunctionDeclaration> overriding = TscriptInheritanceUtil.findOverridingMethods(function);
                if (!overriding.isEmpty()) {
                    List<TscriptClassDeclaration> classes = overriding.stream().map(TscriptMember::getContainingClass).toList();
                    result.add(function.isAbstract()
                            ? marker(element, AllIcons.Gutter.ImplementedMethod, overriding, "Is implemented in " + names(classes), "Implementations of " + function.getName())
                            : marker(element, AllIcons.Gutter.OverridenMethod, overriding, "Is overridden in " + names(classes), "Overriding methods of " + function.getName()));
                }
            }
        }
    }

    private static LineMarkerInfo<?> marker(PsiElement element, Icon icon, List<? extends PsiElement> targets, String tooltip, String popupTitle) {
        return NavigationGutterIconBuilder.create(icon)
                .setTargets(targets)
                .setTooltipText(tooltip)
                .setPopupTitle(popupTitle)
                .setAlignment(GutterIconRenderer.Alignment.RIGHT)
                .createLineMarkerInfo(element);
    }

    private static String names(List<? extends PsiNameIdentifierOwner> elements) {
        StringBuilder text = new StringBuilder();
        int shown = Math.min(elements.size(), 5);
        for (int i = 0; i < shown; i++) {
            if (i > 0) text.append(", ");
            PsiNameIdentifierOwner element = elements.get(i);
            text.append("'").append(element == null ? "?" : element.getName()).append("'");
        }
        if (elements.size() > shown) text.append(" and ").append(elements.size() - shown).append(" more");
        return text.toString();
    }
}
