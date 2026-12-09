package com.tscript.intellij.actions;

import com.intellij.codeInsight.template.TemplateActionContext;
import com.intellij.codeInsight.template.TemplateContextType;
import com.tscript.intellij.psi.TscriptFile;
import org.jetbrains.annotations.NotNull;

public class TscriptLiveTemplateContext extends TemplateContextType {

    public TscriptLiveTemplateContext() {
        super("Tscript");
    }

    @Override
    public boolean isInContext(@NotNull TemplateActionContext context) {
        return context.getFile() instanceof TscriptFile;
    }
}
