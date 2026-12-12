package com.tscript.intellij;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.openapi.actionSystem.IdeActions;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.highlighting.TscriptColors;

import java.util.List;

/** Colors of standalone functions, member completion by visibility and Enter in doc comments. */
public class TscriptEditorConventionsTest extends BasePlatformTestCase {

    // ------------------------------------------------------------------ standalone functions

    public void testUsagesOfStandaloneFunctionsArePlain() {
        myFixture.configureByText("main.tscript", """
                function helper(x) { return x; }
                var f = helper;
                print(helper(1));
                namespace ns { function inner() {} }
                var g = ns.inner;
                """);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        assertEquals(TscriptColors.FUNCTION_DECLARATION, keyAt(infos, text.indexOf("helper")));
        assertEquals("a reference that is not called", TscriptColors.FUNCTION_CALL, keyAt(infos, text.indexOf("helper;")));
        assertEquals(TscriptColors.FUNCTION_CALL, keyAt(infos, text.indexOf("helper(1)")));
        assertEquals("functions of namespaces too", TscriptColors.FUNCTION_CALL, keyAt(infos, text.indexOf("inner;")));
    }

    public void testImportedFunctionsArePlain() {
        myFixture.addFileToProject("utils.tscript", "function hello() {}");
        myFixture.configureByText("main.tscript", "from utils import hello;\nimport utils.hello;\n");
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        assertEquals(TscriptColors.FUNCTION_CALL, keyAt(infos, text.indexOf("hello")));
        assertEquals(TscriptColors.FUNCTION_CALL, keyAt(infos, text.lastIndexOf("hello")));
    }

    public void testMethodsKeepTheirColors() {
        myFixture.configureByText("main.tscript", """
                class A { public: function run() {} }
                var r = A().run;
                """);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        assertEquals(TscriptColors.METHOD_DECLARATION, keyAt(infos, text.lastIndexOf("run")));
    }

    private static TextAttributesKey keyAt(List<HighlightInfo> infos, int offset) {
        return infos.stream().filter(i -> i.startOffset == offset && i.forcedTextAttributesKey != null)
                .map(i -> i.forcedTextAttributesKey).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ member completion

    private static final String ACCOUNT = """
            class Account {
            public:
                var owner;
                function deposit(x) { this.<this>; }
                static function open() {}
            protected:
                var history;
            private:
                var balance;
                function audit() {}
                static function secret() {}
            }
            class Savings : Account {
            public:
                function interest() { super.<super>; }
            }
            """;

    private List<String> complete(String text) {
        myFixture.configureByText("main.tscript", text);
        myFixture.completeBasic();
        List<String> strings = myFixture.getLookupElementStrings();
        return strings == null ? List.of() : strings;
    }

    private String account(String thisCaret, String superCaret, String tail) {
        return ACCOUNT.replace("<this>", thisCaret).replace("<super>", superCaret) + tail;
    }

    public void testMemberAccessOffersOnlyPublicMembers() {
        List<String> variants = complete(account("", "", "var a = Account();\na.<caret>\n"));
        assertContainsElements(variants, "owner", "deposit");
        assertDoesntContain(variants, "balance", "audit", "history");
    }

    public void testStaticAccessOffersOnlyPublicMembers() {
        List<String> variants = complete(account("", "", "Account.<caret>\n"));
        assertContainsElements(variants, "open");
        assertDoesntContain(variants, "secret");
    }

    public void testThisOffersAllMembers() {
        List<String> variants = complete(account("<caret>", "", ""));
        assertContainsElements(variants, "owner", "deposit", "history", "balance", "audit");
    }

    public void testSuperOffersPublicAndProtectedMembers() {
        List<String> variants = complete(account("", "<caret>", ""));
        assertContainsElements(variants, "deposit");
        assertDoesntContain(variants, "audit", "balance");
    }

    // ------------------------------------------------------------------ Enter in doc comments

    private void typeEnter(String before, String after) {
        myFixture.configureByText("main.tscript", before);
        myFixture.performEditorAction(IdeActions.ACTION_EDITOR_ENTER);
        myFixture.checkResult(after);
    }

    public void testEnterAfterOpeningCompletesTheDocComment() {
        typeEnter("#*<caret>\nfunction f() {}\n", "#*\n * <caret>\n *#\nfunction f() {}\n");
    }

    public void testEnterAfterOpeningKeepsTheIndentation() {
        typeEnter("class A {\n    #*<caret>\n    function f() {}\n}\n",
                "class A {\n    #*\n     * <caret>\n     *#\n    function f() {}\n}\n");
    }

    public void testEnterAfterOpeningAboveAnotherDocComment() {
        typeEnter("#*<caret>\n#* old *#\nfunction f() {}\n", "#*\n * <caret>\n *#\n#* old *#\nfunction f() {}\n");
    }

    public void testEnterInAClosedCommentContinuesTheLine() {
        typeEnter("#*\n * text<caret>\n *#\n", "#*\n * text\n * <caret>\n *#\n");
    }

    public void testEnterAfterAClosedOpeningIsPlain() {
        typeEnter("#*<caret> done *#\n", "#*\n <caret>done *#\n");
    }

    public void testEnterInStringsIsPlain() {
        typeEnter("var s = \"#*\";<caret>\n", "var s = \"#*\";\n<caret>\n");
    }
}
