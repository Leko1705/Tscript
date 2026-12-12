package com.tscript.intellij;

import com.intellij.psi.PsiElement;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.usageView.UsageInfo;

import java.util.Collection;

public class TscriptRefactoringTest extends BasePlatformTestCase {

    public void testRenameLocalVariable() {
        myFixture.configureByText("test.tscript", "function f() { var co<caret>unt = 1; count += 1; return count; }");
        myFixture.renameElementAtCaret("total");
        myFixture.checkResult("function f() { var total = 1; total += 1; return total; }");
    }

    public void testRenameFunctionAcrossFiles() {
        myFixture.addFileToProject("main.tscript", "import utils.hello;\nimport utils;\nhello();\nutils.hello();\n");
        myFixture.configureByText("utils.tscript", "function hel<caret>lo() {}\n");
        myFixture.renameElementAtCaret("greet");
        myFixture.checkResult("function greet() {}\n");
        PsiElement main = myFixture.findFileInTempDir("main.tscript") == null ? null
                : getPsiManager().findFile(myFixture.findFileInTempDir("main.tscript"));
        assertNotNull(main);
        assertEquals("import utils.greet;\nimport utils;\ngreet();\nutils.greet();\n", main.getText());
    }

    public void testRenameMember() {
        myFixture.configureByText("test.tscript", """

                class A { public: var va<caret>lue; function get() { return this.value + value; } }
                print(A().value);
                """);
        myFixture.renameElementAtCaret("amount");
        myFixture.checkResult("""

                class A { public: var amount; function get() { return this.amount + amount; } }
                print(A().amount);
                """);
    }

    public void testFindUsages() {
        myFixture.configureByText("test.tscript", "function tar<caret>get() {}\ntarget();\nvar x = target;\n");
        Collection<UsageInfo> usages = myFixture.findUsages(myFixture.getElementAtCaret());
        assertEquals(2, usages.size());
    }
}
