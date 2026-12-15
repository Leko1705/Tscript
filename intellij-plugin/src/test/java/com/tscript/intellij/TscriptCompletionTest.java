package com.tscript.intellij;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.util.List;

public class TscriptCompletionTest extends BasePlatformTestCase {

    private List<String> complete(String text) {
        myFixture.configureByText("test.tscript", text);
        myFixture.completeBasic();
        List<String> strings = myFixture.getLookupElementStrings();
        return strings == null ? List.of() : strings;
    }

    public void testLocalsAndBuiltins() {
        List<String> variants = complete("function f(param) { var local = 1; <caret> }");
        assertContainsElements(variants, "param", "local", "f", "print", "String", "var", "if", "return");
    }

    public void testMembersOfClass() {
        List<String> variants = complete("""

                class A { public: var field; function method() {} }
                var a = A();
                a.<caret>
                """);
        assertContainsElements(variants, "field", "method");
        assertDoesntContain(variants, "print", "var");
    }

    public void testStringMembers() {
        List<String> variants = complete("\"abc\".<caret>");
        assertContainsElements(variants, "size", "split", "toUpperCase");
    }

    public void testClassBodyKeywords() {
        List<String> variants = complete("class A {\n<caret>\n}");
        assertContainsElements(variants, "public", "private", "protected", "function", "constructor", "static");
    }

    public void testNamespaceBodyKeywords() {
        List<String> variants = complete("namespace N {\n<caret>\n}");
        assertContainsElements(variants, "function", "class", "var", "for", "if", "print", "use");
        variants = complete("namespace N {\nvar a = 1;\nprint(a);\n<caret>\n}");
        assertContainsElements(variants, "function", "for", "a");
    }

    public void testImportedModules() {
        myFixture.addFileToProject("utils.tscript", "function hello() {}");
        myFixture.configureByText("test.tscript", "import u<caret>");
        myFixture.completeBasic(); // the only variant is inserted directly
        myFixture.checkResult("import utils<caret>");
        myFixture.configureByText("other.tscript", "import utils.<caret>");
        myFixture.completeBasic();
        assertContainsElements(myFixture.getLookupElementStrings(), "hello");
    }

    private void addPackages() {
        myFixture.addFileToProject("tscript.toml", "[package]\nname = \"demo\"\n");
        myFixture.addFileToProject("src/shapes/__init__.tscript", "function area() {}\nclass Circle {}");
        myFixture.addFileToProject("src/shapes/round.tscript", "function radius() {}");
        myFixture.addFileToProject("src/utils.tscript", "function hello() {}");
    }

    public void testFromImportCompletesModulesWhileTyped() {
        addPackages();
        assertSameElements(complete("from <caret>"), "test", "shapes", "utils");
        assertEquals("only modules, no members of shapes", List.of("round"), complete("from shapes.<caret>"));
        assertEquals(List.of("round"), complete("from shapes.<caret> import radius;"));
        assertSameElements(complete("from <caret> import area;"), "test", "shapes", "utils");
        myFixture.configureByText("test.tscript", "from sha<caret>");
        myFixture.completeBasic();
        myFixture.checkResult("from shapes<caret>");
    }

    public void testFromImportCompletesEveryNameOfTheList() {
        addPackages();
        assertSameElements(complete("from shapes import area, <caret>"), "area", "Circle", "round");
        assertEquals(List.of("radius"), complete("from shapes import area, round.<caret>"));
    }

    public void testFromImportCompletesTheImportKeyword() {
        addPackages();
        assertEquals(List.of("import", "use"), complete("from shapes <caret>"));
    }

    public void testFromImportCompletesMembersAndModulesOfThePackage() {
        addPackages();
        List<String> variants = complete("from shapes import <caret>");
        assertSameElements(variants, "area", "Circle", "round");
        assertSameElements(complete("from shapes import <caret>\nprint(1);"), "area", "Circle", "round");
        assertEquals(List.of("radius"), complete("from shapes.round import <caret>"));
    }

    public void testFromUseIsNoImport() {
        List<String> variants = complete("var obj = 1;\nfrom obj use <caret>");
        assertDoesntContain(variants, "import");
    }

    public void testNamespaceAfterUse() {
        String declarations = "namespace shapes { function area() {} }\n";
        assertContainsElements(complete(declarations + "use <caret>"), "namespace", "shapes");
        assertContainsElements(complete(declarations + "use shapes.area, <caret>"), "namespace", "shapes");
        assertContainsElements(complete(declarations + "use n<caret>"), "namespace");
        assertContainsElements(complete(declarations + "use <caret>\nprint(1);"), "namespace", "shapes");
        assertContainsElements(complete(declarations + "from shapes use <caret>"), "namespace");
        assertContainsElements(complete("namespace outer {\n" + declarations + "use <caret>\n}"), "namespace", "shapes");
        // no other keywords, and no second 'namespace'
        assertDoesntContain(complete(declarations + "use <caret>"), "var", "this", "function");
        assertDoesntContain(complete(declarations + "use namespace <caret>"), "namespace");
    }

    public void testUseNamespaceInsertsSpace() {
        myFixture.configureByText("test.tscript", "namespace shapes {}\nuse namesp<caret>");
        myFixture.completeBasic();
        myFixture.checkResult("namespace shapes {}\nuse namespace <caret>");
    }

    public void testFunctionInsertsParentheses() {
        myFixture.configureByText("test.tscript", "function compute(a) {}\ncomp<caret>");
        myFixture.completeBasic();
        myFixture.checkResult("function compute(a) {}\ncompute(<caret>)");
    }

    // ---------------------------------------------------------------- keywords of control statements

    private static final List<String> STATEMENT_ONLY = List.of("var", "if", "while", "return", "class");

    private void assertOnlyFollowKeyword(String keyword, String text) {
        List<String> variants = complete(text);
        assertContainsElements(variants, keyword);
        assertDoesntContain(variants, STATEMENT_ONLY);
        // the same inside a function body
        variants = complete("function f(x) {\n" + text + "\n}");
        assertContainsElements(variants, keyword);
        assertDoesntContain(variants, STATEMENT_ONLY);
    }

    public void testThenAfterTheSwitchValue() {
        assertOnlyFollowKeyword("then", "var x = 1;\nswitch x <caret>");
        assertOnlyFollowKeyword("then", "enum Color { RED }\nswitch Color.RED <caret>");
        assertOnlyFollowKeyword("then", "var x = 1;\nswitch x <caret> {\n}");
    }

    public void testDoAfterTheCaseValue() {
        assertOnlyFollowKeyword("do", "var x = 1;\nswitch x then {\ncase 1 <caret>\n}");
        assertOnlyFollowKeyword("do", "enum Color { RED }\nswitch Color.RED then {\ncase Color.RED <caret>\n}");
        assertOnlyFollowKeyword("do", "var x = 1;\nswitch x then {\ncase 1 <caret>\ncase 2 do print(2);\n}");
    }

    public void testFollowKeywordsOfOtherStatements() {
        assertOnlyFollowKeyword("then", "var x = 1;\nif x <caret>");
        assertOnlyFollowKeyword("do", "var x = 1;\nwhile x <caret>");
        assertOnlyFollowKeyword("in", "for var i <caret>");
        assertOnlyFollowKeyword("do", "for var i in 0:3 <caret>");
        assertOnlyFollowKeyword("do", "try { } catch var e <caret>");
    }

    public void testCaseAndDefaultInTheSwitchBody() {
        for (String text : List.of(
                "var x = 1;\nswitch x then {\n<caret>\n}",
                "var x = 1;\nswitch x then {\ncase 1 do print(1);\n<caret>\n}",
                "var x = 1;\nswitch x then {\ncase 1 do { print(1); }\n<caret>\n}",
                "var x = 1;\nswitch x then {\ncase 1 do print(1);\n<caret>\ncase 2 do print(2);\n}")) {
            for (String code : List.of(text, "function f(x) {\n" + text + "\n}")) {
                List<String> variants = complete(code);
                assertContainsElements(variants, "case", "default");
                assertDoesntContain(variants, STATEMENT_ONLY);
            }
        }
        List<String> variants = complete("var x = 1;\nswitch x then {\ndefault print(0);\n<caret>\n}");
        assertContainsElements(variants, "case");
        assertDoesntContain(variants, "default");
    }

    public void testCaseKeywordIsInsertedWithASpace() {
        myFixture.configureByText("test.tscript", "var x = 1;\nswitch x then {\nca<caret>\n}");
        myFixture.completeBasic();
        myFixture.checkResult("var x = 1;\nswitch x then {\ncase <caret>\n}");
    }

    public void testStatementsAfterDoAndDefault() {
        for (String text : List.of(
                "var x = 1;\nswitch x then {\ncase 1 do <caret>\n}",
                "var x = 1;\nswitch x then {\ndefault <caret>\n}",
                "var x = 1;\nswitch x then {\ncase 1 do {\n<caret>\n}\n}",
                "var x = 1;\nswitch x then {\ndefault {\n<caret>\n}\n}")) {
            for (String code : List.of(text, "function f(x) {\n" + text + "\n}")) {
                List<String> variants = complete(code);
                assertContainsElements(variants, "if", "var", "break", "return", "x");
                assertDoesntContain(variants, "case", "default");
            }
        }
    }
}
