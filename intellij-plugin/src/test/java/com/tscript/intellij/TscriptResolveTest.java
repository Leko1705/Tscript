package com.tscript.intellij;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.resolve.TscriptBuiltins;

public class TscriptResolveTest extends BasePlatformTestCase {

    private PsiElement resolveAtCaret(String text) {
        myFixture.configureByText("test.tscript", text);
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull("no reference at caret", reference);
        return reference.resolve();
    }

    private void assertResolvesTo(String text, Class<?> type, String name) {
        PsiElement target = resolveAtCaret(text);
        assertNotNull("unresolved", target);
        assertInstanceOf(target, type);
        assertEquals(name, ((TscriptNamedElement) target).getName());
    }

    public void testLocalVariable() {
        assertResolvesTo("function f() { var abc = 1; print(a<caret>bc); }", TscriptVariable.class, "abc");
    }

    public void testParameter() {
        assertResolvesTo("function f(xy) { return x<caret>y; }", TscriptParameter.class, "xy");
    }

    public void testVariableNotVisibleBeforeDeclaration() {
        PsiElement target = resolveAtCaret("function f() { print(a<caret>bc); var abc = 1; }");
        assertNull(target);
    }

    public void testFunctionsAreHoisted() {
        assertResolvesTo("<caret>g(); function g() {}", TscriptFunctionDeclaration.class, "g");
    }

    public void testGlobalFromFunction() {
        assertResolvesTo("var counter = 0; function f() { return coun<caret>ter; }", TscriptVariable.class, "counter");
    }

    public void testLambdaSeesOnlyClosuresAndGlobals() {
        assertResolvesTo("function f() { var local = 1; var l = function [k = local]() { return <caret>k; }; }", TscriptParameter.class, "k");
        assertNull(resolveAtCaret("function f() { var local = 1; var l = function() { return loc<caret>al; }; }"));
        // the closure initializer is evaluated in the enclosing scope
        assertResolvesTo("function f() { var local = 1; var l = function [k = loc<caret>al]() { return k; }; }", TscriptVariable.class, "local");
    }

    public void testLoopAndCatchVariables() {
        assertResolvesTo("for var item in [1] do print(it<caret>em);", TscriptVariable.class, "item");
        assertResolvesTo("try f(); catch var ex do print(e<caret>x);", TscriptVariable.class, "ex");
    }

    public void testClassMembersAndInheritance() {
        String code = """
                class A {
                public:
                    var name;
                    function greet() { return "hi"; }
                }
                class B : A {
                public:
                    function test() { return %s; }
                }
                """;
        assertResolvesTo(String.format(code, "gr<caret>eet()"), TscriptFunctionDeclaration.class, "greet");
        assertResolvesTo(String.format(code, "this.na<caret>me"), TscriptVariable.class, "name");
        assertResolvesTo(String.format(code, "super.gre<caret>et()"), TscriptFunctionDeclaration.class, "greet");
        assertResolvesTo(String.format(code, "A().gre<caret>et()"), TscriptFunctionDeclaration.class, "greet");
        assertResolvesTo("class A {} class B : <caret>A {}", TscriptClassDeclaration.class, "A");
    }

    public void testNamespacesAndEnums() {
        assertResolvesTo("namespace math { function abs(x) {} } math.a<caret>bs(1);", TscriptFunctionDeclaration.class, "abs");
        assertResolvesTo("enum Color { RED, GREEN } print(Color.GR<caret>EEN);", TscriptEnumConstant.class, "GREEN");
    }

    public void testBuiltins() {
        PsiElement print = resolveAtCaret("pri<caret>nt(1);");
        assertInstanceOf(print, TscriptFunctionDeclaration.class);
        assertTrue(TscriptBuiltins.isBuiltinsFile(print.getContainingFile()));
        assertResolvesTo("var s = \"abc\"; s.si<caret>ze();", TscriptFunctionDeclaration.class, "size");
        assertResolvesTo("[1, 2].pu<caret>sh(3);", TscriptFunctionDeclaration.class, "push");
        assertResolvesTo("String.jo<caret>in([\"a\"], \",\");", TscriptFunctionDeclaration.class, "join");
    }

    public void testUnresolvableSuperClassMakesNamesUnknown() {
        myFixture.configureByText("test.tscript", "class B : missing.A { public: function f() { return inher<caret>ited; } }");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNull(reference.resolve());
        assertTrue(reference.isSoft());
    }

    public void testNamedArgument() {
        assertResolvesTo("function f(a, b = 1) {} f(1, b<caret> = 2);", TscriptParameter.class, "b");
        assertResolvesTo("class P { public: constructor(x, y) {} } P(1, y<caret> = 2);", TscriptParameter.class, "y");
    }

    public void testImportsAcrossFiles() {
        myFixture.addFileToProject("utils.tscript", """

                function hello(name = "") { print("hello " + name); }
                class Helper { public: function help() {} }
                """);
        assertResolvesTo("import utils;\nutils.hel<caret>lo();", TscriptFunctionDeclaration.class, "hello");
        assertResolvesTo("import utils.hello;\nhel<caret>lo();", TscriptFunctionDeclaration.class, "hello");
        assertResolvesTo("from utils import Helper;\nHelper().he<caret>lp();", TscriptFunctionDeclaration.class, "help");
        assertResolvesToFile("import ut<caret>ils;", "utils.tscript");
        assertResolvesTo("import utils.hel<caret>lo;", TscriptFunctionDeclaration.class, "hello");
    }

    public void testDottedModuleNames() {
        myFixture.addFileToProject("tscript.toml", "[package]\nname = \"demo\"\n");
        myFixture.addFileToProject("src/lib/vec.tscript", "function dot(a, b) {}");
        assertResolvesTo("import lib.vec;\nvec.d<caret>ot(1, 2);", TscriptFunctionDeclaration.class, "dot");
        assertResolvesToFile("import lib.v<caret>ec;", "vec.tscript");
    }

    private void assertResolvesToFile(String text, String fileName) {
        PsiElement module = resolveAtCaret(text);
        assertInstanceOf(module, com.tscript.intellij.psi.TscriptFile.class);
        assertEquals(fileName, ((com.tscript.intellij.psi.TscriptFile) module).getName());
    }

    /** A file without a module declaration is imported by its file name. */
    public void testImportOfFileWithoutModuleDeclaration() {
        myFixture.addFileToProject("src/helpers.tscript", "function triple(x) { return 3 * x; }");
        assertResolvesTo("import helpers;\nhelpers.tri<caret>ple(2);", TscriptFunctionDeclaration.class, "triple");
        assertResolvesTo("from helpers import triple;\ntri<caret>ple(2);", TscriptFunctionDeclaration.class, "triple");
        PsiElement module = resolveAtCaret("import help<caret>ers;");
        assertInstanceOf(module, com.tscript.intellij.psi.TscriptFile.class);
        assertEquals("helpers.tscript", ((com.tscript.intellij.psi.TscriptFile) module).getName());
    }

    /** {@code from m import a, b.c;} imports every name of the list. */
    public void testFromImportOfSeveralNames() {
        myFixture.addFileToProject("src/helpers.tscript", "function triple(x) { return 3 * x; }\nfunction twice(x) { return 2 * x; }\nnamespace inner { function half(x) { return x / 2; } }");
        String imports = "from helpers import triple, twice, inner.half;\n";
        assertResolvesTo(imports + "tri<caret>ple(2);", TscriptFunctionDeclaration.class, "triple");
        assertResolvesTo(imports + "twi<caret>ce(2);", TscriptFunctionDeclaration.class, "twice");
        assertResolvesTo(imports + "ha<caret>lf(2);", TscriptFunctionDeclaration.class, "half");
        assertResolvesTo("from helpers import triple, tw<caret>ice;", TscriptFunctionDeclaration.class, "twice");
        assertResolvesTo("from helpers import triple, inner.ha<caret>lf;", TscriptFunctionDeclaration.class, "half");
        PsiElement module = resolveAtCaret("from help<caret>ers import triple, twice;");
        assertInstanceOf(module, com.tscript.intellij.psi.TscriptFile.class);
    }
}
