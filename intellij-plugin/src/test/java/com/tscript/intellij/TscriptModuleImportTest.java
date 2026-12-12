package com.tscript.intellij;

import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.docs.TscriptDocumentationProvider;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.psi.TscriptFunctionDeclaration;

/** The segments of import statements: modules, packages and directories, with their docs. */
public class TscriptModuleImportTest extends BasePlatformTestCase {

    private final TscriptDocumentationProvider provider = new TscriptDocumentationProvider();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("tscript.toml", "[package]\nname = \"demo\"\n");
        myFixture.addFileToProject("src/json.tscript", """
                #*
                 * Converting values to **JSON** and back.
                 *#
                import strings;

                #* Converts a value. *#
                function stringify(value) { return ""; }
                """);
        myFixture.addFileToProject("src/strings.tscript", "function trim(s) { return s; }\n");
        myFixture.addFileToProject("src/plain.tscript", """
                #* The doc of the function, not of the module. *#
                function f() {}
                """);
        myFixture.addFileToProject("src/shapes/__init__.tscript", """
                #* Geometric shapes. *#

                function area() {}
                """);
        myFixture.addFileToProject("src/shapes/round.tscript", "function radius() {}\n");
        myFixture.addFileToProject("src/games/arcade/snake.tscript", "#* The snake game. *#\n\nfunction run() {}\n");
    }

    private PsiElement resolve(String text) {
        myFixture.configureByText("main.tscript", text);
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull("no reference at the caret", reference);
        return reference.resolve();
    }

    private String doc(PsiElement target) {
        return provider.generateDoc(target, null);
    }

    public void testModuleResolvesToItsFileAndShowsItsDocComment() {
        PsiElement target = resolve("import js<caret>on;");
        assertInstanceOf(target, TscriptFile.class);
        assertEquals("json.tscript", ((TscriptFile) target).getName());
        String doc = doc(target);
        assertNotNull(doc);
        assertTrue(doc, doc.contains("<b>module</b> json"));
        assertTrue(doc, doc.contains("<strong>JSON</strong>") || doc.contains("<b>JSON</b>"));
        assertFalse(doc, doc.contains("Converts a value"));
        assertNotNull(provider.getQuickNavigateInfo(target, null));
    }

    public void testFromImportModulesShowTheirDocsToo() {
        String doc = doc(resolve("from js<caret>on import stringify;"));
        assertTrue(doc, doc.contains("JSON"));
        // the imported member keeps its own doc
        PsiElement member = resolve("from json import stri<caret>ngify;");
        assertInstanceOf(member, TscriptFunctionDeclaration.class);
        assertTrue(doc(member), doc(member).contains("Converts a value"));
    }

    public void testTheDocOfTheFirstDeclarationIsNoModuleDoc() {
        String doc = doc(resolve("import pla<caret>in;"));
        assertFalse(String.valueOf(doc), String.valueOf(doc).contains("The doc of the function"));
    }

    public void testPackageResolvesToItsInitFile() {
        PsiElement target = resolve("import sha<caret>pes.round;");
        assertInstanceOf(target, TscriptFile.class);
        assertEquals("__init__.tscript", ((TscriptFile) target).getName());
        assertTrue(doc(target), doc(target).contains("Geometric shapes") && doc(target).contains("<b>package</b> shapes"));
        PsiElement module = resolve("import shapes.rou<caret>nd;");
        assertEquals("round.tscript", ((TscriptFile) module).getName());
    }

    public void testDirectoriesResolveToTheDirectoryAndHaveNoDoc() {
        PsiElement games = resolve("import ga<caret>mes.arcade.snake;");
        assertInstanceOf(games, PsiDirectory.class);
        assertEquals("games", ((PsiDirectory) games).getName());
        assertNull(doc(games));
        assertNull(provider.getQuickNavigateInfo(games, null));

        PsiElement arcade = resolve("from games.arc<caret>ade.snake import run;");
        assertInstanceOf(arcade, PsiDirectory.class);
        assertEquals("arcade", ((PsiDirectory) arcade).getName());

        PsiElement snake = resolve("import games.arcade.sna<caret>ke;");
        assertEquals("snake.tscript", ((TscriptFile) snake).getName());
        assertTrue(doc(snake), doc(snake).contains("The snake game"));
    }

    public void testDirectoriesWithoutModulesBelowStayUnresolved() {
        myFixture.addFileToProject("src/empty/readme.txt", "no modules here");
        assertNull(resolve("import em<caret>pty;"));
    }

    public void testUsagesOfAnImportedModuleShowItsDoc() {
        PsiElement target = resolve("import json;\njs<caret>on.stringify(1);");
        assertNotNull(target);
        String doc = doc(target);
        assertNotNull(doc);
        assertTrue(doc, doc.contains("JSON"));
    }

    /** What the editor uses for Ctrl+Click and the documentation popup. */
    private PsiElement editorTarget(String text) {
        myFixture.configureByText("main.tscript", text);
        return com.intellij.codeInsight.TargetElementUtil.findTargetElement(myFixture.getEditor(),
                com.intellij.codeInsight.TargetElementUtil.getInstance().getAllAccepted());
    }

    public void testTheEditorTargetsTheModuleFilesAndDirectories() {
        PsiElement json = editorTarget("import js<caret>on;");
        assertInstanceOf(json, TscriptFile.class);
        assertTrue(doc(json), doc(json).contains("JSON"));
        assertEquals("__init__.tscript", ((TscriptFile) editorTarget("import sha<caret>pes.round;")).getName());
        assertInstanceOf(editorTarget("import ga<caret>mes.arcade.snake;"), PsiDirectory.class);
        assertInstanceOf(editorTarget("from js<caret>on import stringify;"), TscriptFile.class);
        assertInstanceOf(editorTarget("from json import string<caret>ify;"), TscriptFunctionDeclaration.class);
    }

    /** The documentation as the IDE builds it: with the providers it picks for the target. */
    private String ideDoc(String text) {
        PsiElement target = editorTarget(text);
        PsiElement original = myFixture.getFile().findElementAt(myFixture.getCaretOffset());
        return com.intellij.codeInsight.documentation.DocumentationManager.getProviderFromElement(target, original)
                .generateDoc(target, original);
    }

    public void testTheIdeShowsModuleDocsAndNothingForDirectories() {
        String json = ideDoc("import js<caret>on;");
        assertTrue(String.valueOf(json), json != null && json.contains("JSON"));
        assertNull(ideDoc("import ga<caret>mes.arcade.snake;"));
    }
}
