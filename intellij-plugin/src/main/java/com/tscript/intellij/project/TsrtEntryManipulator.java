package com.tscript.intellij.project;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.AbstractElementManipulator;
import com.intellij.psi.PsiFileFactory;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TsrtEntryManipulator extends AbstractElementManipulator<TsrtEntry> {

    @Override
    public @Nullable TsrtEntry handleContentChange(@NotNull TsrtEntry element, @NotNull TextRange range, String newContent)
            throws IncorrectOperationException {
        String text = range.replace(element.getText(), newContent);
        var file = PsiFileFactory.getInstance(element.getProject()).createFileFromText("dummy.tsrt", TsrtFileType.INSTANCE, text);
        TsrtEntry replacement = PsiTreeUtil.findChildOfType(file, TsrtEntry.class);
        if (replacement == null) throw new IncorrectOperationException("Invalid project file entry: " + text);
        return (TsrtEntry) element.replace(replacement);
    }

    @Override
    public @NotNull TextRange getRangeInElement(@NotNull TsrtEntry element) {
        TextRange range = element.getArgumentRangeInElement();
        return range != null ? range : TextRange.from(element.getTextLength(), 0);
    }
}
