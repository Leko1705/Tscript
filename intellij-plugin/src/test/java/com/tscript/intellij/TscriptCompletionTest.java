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
        List<String> variants = complete("module m;\nfunction f(param) { var local = 1; <caret> }");
        assertContainsElements(variants, "param", "local", "f", "print", "String", "var", "if", "return");
    }

    public void testMembersOfClass() {
        List<String> variants = complete("""
                module m;
                class A { public: var field; function method() {} }
                var a = A();
                a.<caret>
                """);
        assertContainsElements(variants, "field", "method");
        assertDoesntContain(variants, "print", "var");
    }

    public void testStringMembers() {
        List<String> variants = complete("module m;\n\"abc\".<caret>");
        assertContainsElements(variants, "size", "split", "toUpperCase");
    }

    public void testClassBodyKeywords() {
        List<String> variants = complete("module m;\nclass A {\n<caret>\n}");
        assertContainsElements(variants, "public", "private", "protected", "function", "constructor", "static");
    }

    public void testImportedModules() {
        myFixture.addFileToProject("utils.tscript", "module utils;\nfunction hello() {}");
        myFixture.configureByText("test.tscript", "module m;\nimport u<caret>");
        myFixture.completeBasic(); // the only variant is inserted directly
        myFixture.checkResult("module m;\nimport utils<caret>");
        myFixture.configureByText("other.tscript", "module other;\nimport utils.<caret>");
        myFixture.completeBasic();
        assertContainsElements(myFixture.getLookupElementStrings(), "hello");
    }

    public void testFunctionInsertsParentheses() {
        myFixture.configureByText("test.tscript", "module m;\nfunction compute(a) {}\ncomp<caret>");
        myFixture.completeBasic();
        myFixture.checkResult("module m;\nfunction compute(a) {}\ncompute(<caret>)");
    }
}
