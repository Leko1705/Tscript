package com.tscript.intellij.graphics;

import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

/** The "Tscript Graphics" tool window with the canvas and the turtle of the running program. */
public final class TscriptGraphicsToolWindowFactory implements ToolWindowFactory, DumbAware {

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        Content content = ContentFactory.getInstance().createContent(null, "", false);
        TscriptGraphicsPanel panel = new TscriptGraphicsPanel(TscriptGraphicsService.getInstance(project), content);
        content.setComponent(panel);
        content.setPreferredFocusableComponent(panel.getCanvas());
        toolWindow.getContentManager().addContent(content);
    }
}
