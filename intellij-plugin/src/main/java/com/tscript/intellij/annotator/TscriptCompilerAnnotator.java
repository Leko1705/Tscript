package com.tscript.intellij.annotator;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.ExternalAnnotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.source.utils.Location;
import com.tscript.compiler.tools.TscriptCompiler;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.resolve.TscriptBuiltins;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Runs the real Tscript compiler on the file and reports the compile error (the compiler stops
 * at the first error). This reports everything the compiler checks, e.g. unknown symbols,
 * visibility violations and invalid inheritance.
 */
public class TscriptCompilerAnnotator extends ExternalAnnotator<TscriptCompilerAnnotator.Input, TscriptCompilerAnnotator.Result> {

    private static final Logger LOG = Logger.getInstance(TscriptCompilerAnnotator.class);
    private static final Object COMPILER_LOCK = new Object();

    /**
     * @param path the path of the file (for included files and the module name), or null
     * @param checkstyle whether the project file enables the style checks ({@code checkstyle on})
     */
    public record Input(String text, String path, boolean checkstyle, java.util.Map<java.nio.file.Path, String> unsaved) {
        public Input(String text, String path, boolean checkstyle) {
            this(text, path, checkstyle, java.util.Map.of());
        }
    }

    /** @param includedFile the included file the error is in (line -2), else null */
    public record Result(String message, int startOffset, int endOffset, int line, String includedFile) {

        Result(String message, int startOffset, int endOffset, int line) {
            this(message, startOffset, endOffset, line, null);
        }

    }

    @Override
    public @Nullable Input collectInformation(@NotNull PsiFile file) {
        if (!(file instanceof TscriptFile) || TscriptBuiltins.isBuiltinsFile(file) || com.tscript.intellij.debugger.TscriptDebuggerEditorsProvider.isDebuggerFragment(file)) return null;
        // syntax errors are already reported by the IDE parser
        if (PsiTreeUtil.hasErrorElements(file)) return null;
        var virtualFile = file.getOriginalFile().getVirtualFile();
        TscriptFile tscriptFile = (TscriptFile) file;
        boolean includes = !tscriptFile.getIncludes().isEmpty();
        // files of other file systems (e.g. in memory) keep their path only to resolve includes
        String path = virtualFile == null || !virtualFile.isInLocalFileSystem() && !includes ? null : virtualFile.getPath();
        java.util.Map<java.nio.file.Path, String> sources = java.util.Map.of();
        if (includes) {
            sources = unsavedTscriptFiles();
            collectIncludedFiles(tscriptFile, sources, new java.util.HashSet<>());
        }
        return new Input(file.getText(), path, isCheckstyleEnabled(tscriptFile), sources);
    }

    /**
     * The texts of the files the file includes (directly or indirectly) as the IDE resolves them:
     * the compiler reads them from here, so it sees the same files as the editor (also files that
     * are not saved or not on disk).
     */
    private static void collectIncludedFiles(TscriptFile file, java.util.Map<java.nio.file.Path, String> sources,
                                             java.util.Set<TscriptFile> visited) {
        if (!visited.add(file)) return;
        for (var include : file.getIncludes()) {
            TscriptFile included = include.resolveFile();
            if (included == null || included.getVirtualFile() == null) continue;
            try {
                sources.putIfAbsent(java.nio.file.Path.of(included.getVirtualFile().getPath()).toAbsolutePath().normalize(),
                        included.getText());
            }
            catch (java.nio.file.InvalidPathException ignored) {
                continue;
            }
            collectIncludedFiles(included, sources, visited);
        }
    }

    /**
     * The texts of the Tscript files with unsaved changes: the compiler reads included files
     * from them (otherwise symbols of an included file that was not saved yet are unknown).
     */
    private static java.util.Map<java.nio.file.Path, String> unsavedTscriptFiles() {
        java.util.Map<java.nio.file.Path, String> result = new java.util.HashMap<>();
        var documentManager = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance();
        for (Document document : documentManager.getUnsavedDocuments()) {
            var file = documentManager.getFile(document);
            if (file == null || !file.isInLocalFileSystem() || !"tscript".equalsIgnoreCase(file.getExtension())) continue;
            try {
                result.put(java.nio.file.Path.of(file.getPath()).toAbsolutePath().normalize(), document.getText());
            }
            catch (java.nio.file.InvalidPathException ignored) {
            }
        }
        return result;
    }

    @Override
    public @Nullable Result doAnnotate(Input input) {
        if (input == null) return null;
        String text = input.text();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try {
            synchronized (COMPILER_LOCK) {
                java.util.List<String> args = new java.util.ArrayList<>();
                if (input.path() != null) {
                    args.add("--source");
                    args.add(input.path());
                }
                if (input.checkstyle()) args.add("--checkstyle");
                com.tscript.compiler.impl.parse.IncludeResolver.withSources(input.unsaved()::get, () -> {
                    new TscriptCompiler().run(new ByteArrayInputStream(bytes), OutputStream.nullOutputStream(), args.toArray(new String[0]));
                    return null;
                });
            }
            return null;
        }
        catch (CompileException e) {
            Location location = e.location;
            // shown by the annotator, with a quick fix
            if (e.file == null && com.tscript.intellij.psi.TscriptModuleDeclaration.REMOVED.equals(e.message)) return null;
            if (e.file != null) {
                // the error is in an included file: reported at the include directive
                return new Result(e.message + " (in " + e.file + ", line " + (location == null ? "?" : location.line()) + ")", 0, 0, -2, e.file);
            }
            if (location == null) return new Result(e.message, 0, 0, -1);
            // the compiler counts characters
            int start = location.startPos();
            int end = location.endPos();
            return new Result(e.message, Math.min(start, end), Math.max(start, end), location.line());
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Throwable t) {
            // internal compiler problems must not disturb editing
            LOG.debug("Tscript compiler failed", t);
            return null;
        }
    }

    /** Whether the project file that runs or contains the file has {@code checkstyle on}. */
    private static boolean isCheckstyleEnabled(TscriptFile file) {
        try {
            var projectFile = com.tscript.intellij.run.TscriptRunConfigurationProducer.findProjectFileFor(file);
            if (projectFile == null) return false;
            return com.tscript.intellij.project.TscriptProjectFiles.isCheckstyleEnabled(file.getProject(), projectFile);
        }
        catch (com.intellij.openapi.progress.ProcessCanceledException e) {
            throw e;
        }
        catch (RuntimeException ignored) {
        }
        return false;
    }

    /** The compiler counted bytes of the UTF-8 encoded source in earlier versions. */
    static int byteToCharOffset(String text, int byteOffset) {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            if (bytes >= byteOffset) return i;
            char c = text.charAt(i);
            if (c < 0x80) bytes += 1;
            else if (c < 0x800) bytes += 2;
            else if (Character.isHighSurrogate(c)) {
                bytes += 4;
                i++;
            }
            else bytes += 3;
        }
        return text.length();
    }

    @Override
    public void apply(@NotNull PsiFile file, Result result, @NotNull AnnotationHolder holder) {
        if (result == null) return;
        int length = file.getTextLength();
        int start = Math.max(0, Math.min(result.startOffset(), length));
        int end = Math.max(start, Math.min(result.endOffset(), length));
        TextRange range = new TextRange(start, end);
        if (result.line() == -2 && file instanceof TscriptFile tscriptFile && !tscriptFile.getIncludes().isEmpty()) {
            // at the include that includes the file (also indirectly), else the first one
            var include = TscriptIncludeCollisions.includeOf(tscriptFile, result.includedFile());
            range = (include != null ? include : tscriptFile.getIncludes().get(0)).getTextRange();
        }
        if (range.isEmpty()) {
            Document document = PsiDocumentManager.getInstance(file.getProject()).getDocument(file);
            int line = result.line() - 1;
            if (document != null && line >= 0 && line < document.getLineCount()) {
                range = new TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line));
            }
        }
        if (range.isEmpty() && length > 0) {
            range = start < length ? TextRange.from(start, 1) : TextRange.from(length - 1, 1);
        }
        if (isAtWebDictionaryKey(file, range)) return;
        holder.newAnnotation(HighlightSeverity.ERROR, "Tscript compiler: " + result.message()).range(range).create();
    }

    /** In web-tscript mode an unquoted dictionary key is a string: the compiler's "can not find" does not apply. */
    private static boolean isAtWebDictionaryKey(PsiFile file, TextRange range) {
        PsiElement leaf = file.findElementAt(range.getStartOffset());
        PsiElement ref = leaf == null ? null : leaf.getParent();
        return ref != null && ref.getTextRange().contains(range)
                && com.tscript.intellij.web.TscriptWebModeSettings.isWebDictionaryKey(ref);
    }
}
