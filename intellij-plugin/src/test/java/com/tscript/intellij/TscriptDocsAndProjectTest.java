package com.tscript.intellij;

import com.intellij.execution.RunManager;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.ide.util.projectWizard.WizardContext;
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.roots.AdditionalLibraryRootsListener;
import com.intellij.openapi.roots.SyntheticLibrary;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDocCommentBase;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.docs.TscriptDocumentationProvider;
import com.tscript.intellij.highlighting.TscriptColors;
import com.tscript.intellij.psi.TscriptDocComment;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;
import com.tscript.intellij.run.TscriptCommandLineState;
import com.tscript.intellij.run.TscriptRunConfiguration;
import com.tscript.intellij.run.TscriptRunConfigurationType;
import com.tscript.intellij.tdk.TscriptTdk;
import com.tscript.intellij.tdk.TscriptTdkLibraryProvider;
import com.tscript.intellij.wizard.TscriptNewProjectWizard;
import com.tscript.intellij.wizard.TscriptProjectTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class TscriptDocsAndProjectTest extends BasePlatformTestCase {

    // ------------------------------------------------------------------ block comments

    public void testBlockCommentsHaveTheDocCommentColor() {
        assertEquals(DefaultLanguageHighlighterColors.DOC_COMMENT, TscriptColors.BLOCK_COMMENT.getFallbackAttributeKey());
    }

    public void testMarkdownOfBlockComments() {
        assertEquals("Adds numbers.\n\n- a\n- b\n\n    code", TscriptDocComment.markdownOf("""
                #* Adds numbers.
                 *
                 * - a
                 * - b
                 *
                 *     code
                 *#"""));
        assertEquals("Title\n\nText", TscriptDocComment.markdownOf("""
                #*
                    Title

                    Text
                *#"""));
        assertEquals("one line", TscriptDocComment.markdownOf("#* one line *#"));
    }

    public void testBlockCommentsAreRenderedAsMarkdown() {
        PsiFile file = myFixture.configureByText("doc.tscript", """
                module doc;

                #*
                 * Adds **two** numbers.
                 *
                 * - `a`: the first
                 * - `b`: the second
                 *#
                function add(a, b) { return a + b; }

                ad<caret>d(1, 2);
                """);
        TscriptDocumentationProvider provider = new TscriptDocumentationProvider();
        List<PsiDocCommentBase> comments = new ArrayList<>();
        provider.collectDocComments(file, comments::add);
        assertEquals(1, comments.size());
        assertInstanceOf(comments.get(0).getOwner(), TscriptFunctionDeclaration.class);
        assertSame(comments.get(0), provider.findDocComment(file, comments.get(0).getTextRange()));

        String rendered = provider.generateRenderedDoc(comments.get(0));
        assertNotNull(rendered);
        assertTrue(rendered, rendered.contains("<b>two</b>") || rendered.contains("<strong>two</strong>"));
        assertTrue(rendered, rendered.contains("<li>"));
        assertTrue(rendered, rendered.matches("(?s).*<code>(<span[^>]*>)?a(</span>)?</code>.*"));
        assertFalse(rendered, rendered.contains("*#") || rendered.contains("#*"));

        PsiElement target = file.findReferenceAt(myFixture.getCaretOffset()).resolve();
        String doc = provider.generateDoc(target, null);
        assertTrue(doc, doc.contains("<li>"));
    }

    // ------------------------------------------------------------------ the bundled tdk

    public void testBundledTdkIsExtracted() throws Exception {
        Path dir = TscriptTdk.getDirectory();
        assertTrue(Files.isRegularFile(dir.resolve("std.tscript")));
        // the natives of std are part of the runtime: the tdk needs no project files for them
        assertFalse(Files.exists(dir.resolve("libs/threading.tsrt")));
        assertEquals(dir, TscriptTdk.getDirectory());
    }

    public void testProjectFilesWithOwnTdk() throws Exception {
        Path repository = TscriptTestUtil.repositoryRoot().toPath();
        Path withTdk = Files.createTempDirectory("tscript-own-tdk").resolve("project.tsrt");
        Files.writeString(withTdk, "src src\nrun main\npackage " + repository.resolve("tdk") + "\n");
        assertTrue(TscriptTdk.hasOwnTdk(withTdk, repository));
        Path dir = Files.createTempDirectory("tscript-new");
        TscriptProjectTemplate.create(dir);
        assertFalse(TscriptTdk.hasOwnTdk(dir.resolve(TscriptProjectTemplate.PROJECT_FILE), dir));
    }

    public void testBundledTdkIsAnExternalLibraryAndResolves() {
        VirtualFile tdk = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(TscriptTdk.getDirectory());
        assertNotNull(tdk);
        myFixture.addFileToProject(TscriptProjectTemplate.PROJECT_FILE, TscriptProjectTemplate.files().get(TscriptProjectTemplate.PROJECT_FILE));
        Collection<SyntheticLibrary> libraries = new TscriptTdkLibraryProvider().getAdditionalProjectLibraries(getProject());
        assertEquals(1, libraries.size());
        assertEquals(List.of(tdk), List.copyOf(libraries.iterator().next().getSourceRoots()));

        com.intellij.openapi.application.WriteAction.run(() -> AdditionalLibraryRootsListener.fireAdditionalLibraryChanged(
                getProject(), TscriptTdkLibraryProvider.LIBRARY_NAME, List.of(), List.of(tdk), TscriptTdkLibraryProvider.LIBRARY_NAME));
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());

        myFixture.configureByText("main.tscript", "module main;\nimport std.Thr<caret>ead;\n");
        PsiElement resolved = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        assertNotNull(resolved);
        assertEquals(tdk, resolved.getContainingFile().getVirtualFile().getParent());
    }

    public void testNoBundledTdkWithoutProjectFile() {
        assertEmpty(new TscriptTdkLibraryProvider().getAdditionalProjectLibraries(getProject()));
    }

    // ------------------------------------------------------------------ new projects

    public void testTemplateFilesHaveNoProblems() {
        myFixture.enableInspections(new com.tscript.intellij.inspections.TscriptUnusedVariableInspection(),
                new com.tscript.intellij.inspections.TscriptMissingModuleInspection(),
                new com.tscript.intellij.inspections.TscriptUnresolvedReferenceInspection());
        for (var file : TscriptProjectTemplate.files().entrySet()) myFixture.addFileToProject(file.getKey(), file.getValue());
        for (String file : List.of(TscriptProjectTemplate.PROJECT_FILE, TscriptProjectTemplate.MAIN_FILE)) {
            myFixture.configureFromTempProjectFile(file);
            myFixture.checkHighlighting(true, false, true);
        }
    }

    public void testWizardSteps() {
        assertNotNull(new TscriptNewProjectWizard().createStep(new WizardContext(null, getTestRootDisposable())));
    }

    /** A new project runs with the bundled runtime and tdk, also when it uses the std module. */
    public void testNewProjectRuns() throws Exception {
        Path dir = Files.createTempDirectory("tscript-new-project");
        TscriptProjectTemplate.create(dir);
        assertEquals("Hello, Tscript!", run(dir));

        Files.writeString(dir.resolve(TscriptProjectTemplate.MAIN_FILE), """
                module main;
                import std.Thread;
                var t = Thread(function() { print("from a thread"); });
                t.start();
                """);
        assertEquals("from a thread", run(dir));
    }

    private String run(Path dir) throws Exception {
        TscriptRunConfiguration configuration = (TscriptRunConfiguration) RunManager.getInstance(getProject())
                .createConfiguration("main", TscriptRunConfigurationType.getInstance().getFactory()).getConfiguration();
        configuration.setProjectFile(dir.resolve(TscriptProjectTemplate.PROJECT_FILE).toString());
        configuration.setWorkingDirectory(dir.toString());
        configuration.checkConfiguration();
        GeneralCommandLine commandLine = TscriptCommandLineState.createCommandLine(configuration);
        assertTrue(commandLine.getCommandLineString(), commandLine.getParametersList().getList().contains("--package"));
        ProcessOutput output = new CapturingProcessHandler(commandLine).runProcess(120_000);
        assertEquals(output.getStdout() + output.getStderr(), 0, output.getExitCode());
        return output.getStdout().strip();
    }
}
