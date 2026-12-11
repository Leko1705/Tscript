package com.tscript.intellij;

import com.intellij.codeInsight.documentation.DocumentationManager;
import com.intellij.ide.structureView.StructureViewTreeElement;
import com.intellij.ide.util.treeView.smartTree.TreeElement;
import com.intellij.lang.documentation.DocumentationProvider;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.docs.TscriptDocumentationProvider;
import com.tscript.intellij.highlighting.TscriptColorSettingsPage;
import com.tscript.intellij.structure.TscriptStructureViewModel;

import java.util.Arrays;
import java.util.List;

public class TscriptEditorFeaturesTest extends BasePlatformTestCase {

    public void testStructureView() {
        PsiFile file = myFixture.configureByText("test.tscript", """
                module m;
                var counter = 0;
                function main() { var local = 1; }
                class A { public: var x; constructor(x) {} function f(a, b = 1) {} }
                enum Color { RED, GREEN }
                """);
        TscriptStructureViewModel model = new TscriptStructureViewModel(file, null);
        try {
            StructureViewTreeElement root = model.getRoot();
            List<String> top = Arrays.stream(root.getChildren()).map(e -> e.getPresentation().getPresentableText()).toList();
            assertEquals(List.of("counter", "main()", "A", "Color"), top);
            TreeElement cls = root.getChildren()[2];
            List<String> members = Arrays.stream(cls.getChildren()).map(e -> e.getPresentation().getPresentableText()).toList();
            assertEquals(List.of("constructor(x)", "x", "f(a, b = 1)"), members);
        }
        finally {
            model.dispose();
        }
    }

    public void testFolding() {
        myFixture.configureByText("test.tscript", """
                module m;
                import a;
                import b;
                #* a
                   block comment *#
                function f() {
                    return [
                        1, 2
                    ];
                }
                """);
        myFixture.doHighlighting();
        var regions = myFixture.getEditor().getFoldingModel().getAllFoldRegions();
        List<String> placeholders = Arrays.stream(regions).map(r -> r.getPlaceholderText()).sorted().toList();
        assertEquals(List.of("#*...*#", "...", "[...]", "{...}"), placeholders);
    }

    public void testDocumentationFromComments() {
        myFixture.configureByText("test.tscript", """
                module m;
                # Adds two numbers.
                # Returns the sum.
                function add(a, b = 1) { return a + b; }
                ad<caret>d(1);
                """);
        PsiElement target = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        String doc = new TscriptDocumentationProvider().generateDoc(target, null);
        String text = doc.replaceAll("<[^>]+>", "").replace("&#32;", " ");
        assertTrue(doc, text.contains("function add(a, b = 1)"));
        assertTrue(doc, text.contains("Adds two numbers. Returns the sum."));
    }

    public void testBuiltinDocumentation() {
        myFixture.configureByText("test.tscript", "module m;\npri<caret>nt(1);");
        PsiElement target = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset()).resolve();
        String doc = new TscriptDocumentationProvider().generateDoc(target, null);
        assertTrue(doc, doc.contains("builtin"));
        assertTrue(doc, doc.contains("outputs its argument as a new line"));
    }

    public void testColorSettingsDemoTextParses() {
        String demo = new TscriptColorSettingsPage().getDemoText().replaceAll("</?\\w+>", "");
        PsiFile file = myFixture.configureByText("demo.tscript", demo);
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class));
    }

    public void testCommenter() {
        myFixture.configureByText("test.tscript", "module m;\nprint(<caret>1);\n");
        myFixture.performEditorAction("CommentByLineComment");
        myFixture.checkResult("module m;\n#print(1);\n");
    }

    public void testEnterIndentsBlock() {
        myFixture.configureByText("test.tscript", "module m;\nfunction f() {<caret>}\n");
        myFixture.type("\n");
        myFixture.checkResult("module m;\nfunction f() {\n    <caret>\n}\n");
    }
}
