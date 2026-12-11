package com.tscript.intellij.project;

import com.intellij.codeInsight.completion.*;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.psi.PsiElement;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;

public class TsrtCompletionContributor extends CompletionContributor {

    public TsrtCompletionContributor() {
        extend(CompletionType.BASIC, PlatformPatterns.psiElement().withLanguage(TsrtLanguage.INSTANCE), new CompletionProvider<>() {
            @Override
            protected void addCompletions(@NotNull CompletionParameters parameters, @NotNull ProcessingContext context,
                                          @NotNull CompletionResultSet result) {
                PsiElement position = parameters.getPosition();
                var type = position.getNode().getElementType();
                if (type == TsrtTokenTypes.COMMAND) {
                    for (TsrtCommand command : TsrtCommand.values()) {
                        result.addElement(LookupElementBuilder.create(command.keyword).bold()
                                .withTypeText(command.description, true)
                                .withInsertHandler((ctx, item) -> {
                                    ctx.getDocument().insertString(ctx.getTailOffset(), " ");
                                    ctx.getEditor().getCaretModel().moveToOffset(ctx.getTailOffset());
                                }));
                    }
                }
                else if (type == TsrtTokenTypes.ARGUMENT && position.getParent() instanceof TsrtEntry entry
                        && (entry.getCommand() == TsrtCommand.JIT || entry.getCommand() == TsrtCommand.CHECKSTYLE)) {
                    result.addElement(LookupElementBuilder.create("on").bold());
                    result.addElement(LookupElementBuilder.create("off").bold());
                }
            }
        });
    }
}
