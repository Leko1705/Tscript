package com.tscript.intellij.markers;

import com.intellij.codeInsight.daemon.LineMarkerInfo;
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.editor.markup.GutterIconRenderer;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.lexer.TscriptTokenTypes;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.TscriptCallExpression;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;
import com.tscript.intellij.psi.TscriptLambdaExpression;
import com.tscript.intellij.psi.TscriptPsiUtil;
import com.tscript.intellij.psi.TscriptReferenceExpression;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A gutter icon on the lines where a function calls itself. */
public class TscriptRecursionLineMarkerProvider extends LineMarkerProviderDescriptor {

    @Override
    public @NotNull String getName() {
        return "Tscript recursive call";
    }

    @Override
    public @NotNull Icon getIcon() {
        return AllIcons.Gutter.RecursiveMethod;
    }

    @Override
    public @Nullable LineMarkerInfo<?> getLineMarkerInfo(@NotNull PsiElement element) {
        return null; // needs resolving: see collectSlowLineMarkers
    }

    @Override
    public void collectSlowLineMarkers(@NotNull List<? extends PsiElement> elements, @NotNull Collection<? super LineMarkerInfo<?>> result) {
        Set<Integer> lines = new HashSet<>();
        for (PsiElement element : elements) {
            ProgressManager.checkCanceled();
            if (element.getNode().getElementType() != TscriptTokenTypes.IDENTIFIER) continue;
            if (!isRecursiveCall(element)) continue;
            // one icon per line
            var document = element.getContainingFile().getViewProvider().getDocument();
            int line = document == null ? -1 : document.getLineNumber(element.getTextRange().getStartOffset());
            if (line >= 0 && !lines.add(line)) continue;
            result.add(new LineMarkerInfo<>(element, element.getTextRange(), AllIcons.Gutter.RecursiveMethod,
                    e -> "Recursive call", null, GutterIconRenderer.Alignment.RIGHT, () -> "Recursive call"));
        }
    }

    /** Whether the identifier is the name in a call of the function that contains the call. */
    public static boolean isRecursiveCall(@NotNull PsiElement identifier) {
        if (!(identifier.getParent() instanceof TscriptReferenceExpression reference)) return false;
        if (reference.getReferenceNameElement() != identifier) return false;
        if (!(reference.getParent() instanceof TscriptCallExpression call) || call.getCallee() != reference) return false;
        // 'f()' and 'this.f()'; not 'other.f()' or 'super.f()'
        PsiElement qualifier = reference.getQualifier();
        if (qualifier != null && !TscriptPsiUtil.isOfType(qualifier, TscriptElementTypes.THIS_EXPR)) return false;

        PsiElement owner = PsiTreeUtil.getParentOfType(call, TscriptFunctionDeclaration.class, TscriptLambdaExpression.class);
        if (!(owner instanceof TscriptFunctionDeclaration function)) return false;
        if (!identifier.getText().equals(function.getName())) return false;
        PsiReference ref = reference.getReference();
        PsiElement target = ref == null ? null : ref.resolve();
        if (target != null && !(target instanceof TscriptFunctionDeclaration)) target = reference.resolveDeep();
        return function.equals(target);
    }

}
