package com.tscript.intellij.project;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.tscript.intellij.index.TscriptModuleIndex;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.Set;

public class TsrtAnnotator implements Annotator {

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        if (!(element instanceof TsrtEntry entry)) return;
        PsiElement commandElement = entry.getCommandElement();
        if (commandElement == null) return;
        TsrtCommand command = entry.getCommand();
        if (command == null) {
            holder.newAnnotation(HighlightSeverity.WARNING, "Unknown command '" + entry.getCommandText()
                    + "' (it is ignored by the runtime)").range(commandElement).create();
            return;
        }
        PsiElement argumentElement = entry.getArgumentElement();
        String argument = entry.getArgumentText();
        if (argumentElement == null || argument == null || argument.isEmpty()) {
            holder.newAnnotation(HighlightSeverity.ERROR, "'" + command.keyword + "' requires an argument")
                    .range(TextRange.from(commandElement.getTextRange().getEndOffset(), 0)).afterEndOfLine().create();
            return;
        }
        if (argument.contains(" ") || argument.contains("\t")) {
            holder.newAnnotation(HighlightSeverity.ERROR, "The argument must not contain spaces").range(argumentElement).create();
            return;
        }
        checkDuplicate(entry, command, commandElement, holder);

        switch (command) {
            case JIT, CHECKSTYLE -> {
                if (!argument.equalsIgnoreCase("on") && !argument.equalsIgnoreCase("off")) {
                    holder.newAnnotation(HighlightSeverity.ERROR, "'on' or 'off' expected").range(argumentElement).create();
                }
            }
            case RUN -> {
                if (!DumbService.isDumb(entry.getProject()) && TscriptModuleIndex.findModule(entry.getProject(), argument) == null) {
                    holder.newAnnotation(HighlightSeverity.WARNING, "Can not find module '" + argument + "'").range(argumentElement).create();
                }
            }
            case SRC, ROOT, PACKAGE -> {
                VirtualFile base = TsrtReferences.baseDirectory(entry);
                if (base != null && !argument.startsWith("/") && !argument.matches("^[A-Za-z]:.*")
                        && base.findFileByRelativePath(argument) == null) {
                    holder.newAnnotation(HighlightSeverity.WARNING, "Directory '" + argument
                            + "' does not exist (relative paths are resolved against the working directory)").range(argumentElement).create();
                }
            }
            default -> {
            }
        }
    }

    private static final Set<TsrtCommand> CHECK_DUPLICATES = EnumSet.of(TsrtCommand.OUT, TsrtCommand.RUN, TsrtCommand.INSPECTION, TsrtCommand.SRC);

    private static void checkDuplicate(TsrtEntry entry, TsrtCommand command, PsiElement commandElement, AnnotationHolder holder) {
        if (!CHECK_DUPLICATES.contains(command)) return;
        for (PsiElement prev = entry.getPrevSibling(); prev != null; prev = prev.getPrevSibling()) {
            if (prev instanceof TsrtEntry other && other.getCommand() == command) {
                if (command == TsrtCommand.SRC && !java.util.Objects.equals(other.getArgumentText(), entry.getArgumentText())) continue;
                String message = command == TsrtCommand.SRC ? "Source path already set" : "'" + command.keyword + "' is already set";
                holder.newAnnotation(HighlightSeverity.ERROR, message).range(commandElement).create();
                return;
            }
        }
    }
}
