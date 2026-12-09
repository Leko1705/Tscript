package com.tscript.intellij;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.psi.TscriptModuleDeclaration;

import java.util.List;

public class TsrtTest extends BasePlatformTestCase {

    public void testRunModuleReference() {
        myFixture.addFileToProject("src/main.tscript", "module main;\nprint(1);");
        myFixture.configureByText("project.tsrt", "src src\nout out\nrun ma<caret>in\njit on\n");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        PsiElement target = reference.resolve();
        assertInstanceOf(target, TscriptModuleDeclaration.class);
    }

    public void testAnnotations() {
        myFixture.addFileToProject("src/main.tscript", "module main;\nprint(1);");
        myFixture.configureByText("project.tsrt", "# comment\nsrc src\nfoo bar\njit maybe\nrun\nrun main\nout x\nout y\n");
        List<String> problems = myFixture.doHighlighting().stream().map(HighlightInfo::getDescription).filter(d -> d != null).toList();
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("Unknown command 'foo'")));
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("'on' or 'off' expected")));
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("'run' requires an argument")));
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("'out' is already set")));
    }

    public void testRenameModuleUpdatesProjectFile() {
        myFixture.addFileToProject("project.tsrt", "src src\nrun main\n");
        myFixture.configureByText("main.tscript", "module ma<caret>in;\nprint(1);");
        myFixture.renameElementAtCaret("app");
        myFixture.checkResult("module app;\nprint(1);");
        assertEquals("src src\nrun app\n", getPsiManager().findFile(myFixture.findFileInTempDir("project.tsrt")).getText());
    }

    public void testCompletion() {
        myFixture.configureByText("project.tsrt", "s<caret>");
        myFixture.completeBasic();
        assertContainsElements(myFixture.getLookupElementStrings(), "src");
    }

    /** 'run main' finds src/main.tscript also when it has no module declaration; the file gets a run icon. */
    public void testRunFileWithoutModuleDeclaration() {
        myFixture.addFileToProject("src/main.tscript", "# greeting\nprint(1);");
        myFixture.configureByText("project.tsrt", "src src\nout out\nrun ma<caret>in\n");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        assertInstanceOf(reference.resolve(), com.tscript.intellij.psi.TscriptFile.class);
        assertFalse(myFixture.doHighlighting().stream().map(HighlightInfo::getDescription)
                .anyMatch(d -> d != null && d.contains("main")));

        myFixture.configureFromTempProjectFile("src/main.tscript");
        var file = (com.tscript.intellij.psi.TscriptFile) myFixture.getFile();
        assertNotNull(com.tscript.intellij.run.TscriptRunConfigurationProducer.findProjectFileRunning(file));
        assertFalse(myFixture.findAllGutters().isEmpty());
    }
}
