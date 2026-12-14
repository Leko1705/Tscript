package com.tscript.intellij;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.parser.TscriptElementTypes;
import com.tscript.intellij.psi.*;

import java.util.Collection;

/** The language features of the reference implementation (precedences, use, include, builtin namespaces). */
public class TscriptReferenceFeaturesTest extends BasePlatformTestCase {

    private TscriptPsiElement expression(String code) {
        PsiFile file = myFixture.configureByText("test.tscript", code);
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class));
        PsiElement statement = PsiTreeUtil.findChildOfType(file, TscriptPsiElement.class);
        return (TscriptPsiElement) statement.getFirstChild();
    }

    private static String type(PsiElement element) {
        return element.getNode().getElementType().toString();
    }

    private static PsiElement operand(PsiElement expression, int index) {
        int i = 0;
        for (PsiElement child = expression.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (TscriptElementTypes.EXPRESSIONS.contains(child.getNode().getElementType())) {
                if (i++ == index) return child;
            }
        }
        return null;
    }

    public void testAndBindsStrongerThanOr() {
        TscriptPsiElement e = expression("a or b and c;");
        assertEquals("BINARY_EXPR", type(e));
        assertEquals("b and c", operand(e, 1).getText());
    }

    public void testUnaryMinusBindsWeakerThanPower() {
        TscriptPsiElement e = expression("-2^2;");
        assertEquals("PREFIX_EXPR", type(e));
        assertEquals("2^2", operand(e, 0).getText());
    }

    public void testNotBindsWeakerThanComparisons() {
        TscriptPsiElement e = expression("not a == b and c;");
        assertEquals("BINARY_EXPR", type(e));
        assertEquals("not a == b", operand(e, 0).getText());
        assertEquals("a == b", operand(operand(e, 0), 0).getText());
    }

    public void testRangeBindsWeakerThanAddition() {
        TscriptPsiElement e = expression("a + 1:b - 1;");
        assertEquals("RANGE_EXPR", type(e));
        assertEquals("a + 1", operand(e, 0).getText());
        assertEquals("b - 1", operand(e, 1).getText());
    }

    public void testTrailingCommasAndDictionaryValues() {
        PsiFile file = myFixture.configureByText("test.tscript", "var a = [1, 2, ]; var d = {\"r\": 0:3, \"x\": 1 + 2, };");
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class));
    }

    private PsiElement resolveAtCaret(String text) {
        myFixture.configureByText("test.tscript", text);
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull("no reference at caret", reference);
        return reference.resolve();
    }

    public void testUseWithAlias() {
        PsiElement target = resolveAtCaret("namespace N { function g() {} } use N.g as h; <caret>h();");
        assertInstanceOf(target, TscriptFunctionDeclaration.class);
        assertEquals("g", ((TscriptFunctionDeclaration) target).getName());
    }

    public void testUseList() {
        PsiElement target = resolveAtCaret("namespace N { function g() {} function k() {} } use N.g, N.k; <caret>k();");
        assertEquals("k", ((TscriptFunctionDeclaration) target).getName());
    }

    public void testFromUse() {
        PsiElement target = resolveAtCaret("namespace N { namespace M { function z() {} } } from N use M.<caret>z;");
        assertEquals("z", ((TscriptFunctionDeclaration) target).getName());
        target = resolveAtCaret("namespace N { namespace M { function z() {} } } from N use M.z as y; <caret>y();");
        assertEquals("z", ((TscriptFunctionDeclaration) target).getName());
    }

    public void testUseNamespace() {
        PsiElement target = resolveAtCaret("namespace N { var v = 1; } function f() { use namespace N; return <caret>v; }");
        assertInstanceOf(target, TscriptVariable.class);
    }

    public void testTopLevelUseAppliesToFunctions() {
        PsiElement target = resolveAtCaret("function f() { return <caret>sqrt(2); } use namespace math;");
        assertInstanceOf(target, TscriptFunctionDeclaration.class);
        assertEquals("sqrt", ((TscriptFunctionDeclaration) target).getName());
    }

    /** The class the reference at the caret resolves to, and the namespace it is declared in. */
    private String resolvedClass(String text) {
        PsiElement target = resolveAtCaret(text);
        if (target == null) return null;
        assertInstanceOf(target, TscriptClassDeclaration.class);
        TscriptNamespaceDeclaration namespace = PsiTreeUtil.getParentOfType(target, TscriptNamespaceDeclaration.class);
        return (namespace == null ? "" : namespace.getName() + ".") + ((TscriptClassDeclaration) target).getName();
    }

    public void testSuperClassImportedByUse() {
        String n = "namespace N { class C { public: function f() { return 1; } } } ";
        assertEquals("N.C", resolvedClass(n + "use N.C; class D : <caret>C {}"));
        assertEquals("N.C", resolvedClass(n + "use N.C as Base; class D : <caret>Base {}"));
        assertEquals("N.C", resolvedClass(n + "use namespace N; class D : <caret>C {}"));
        assertEquals("N.C", resolvedClass(n + "use N; class D : N.<caret>C {}"));
        assertEquals("N.C", resolvedClass(n + "function g() { use N.C; class D : <caret>C {} }"));
        assertEquals("N.C", resolvedClass(n + "namespace S { use N.C; class D : <caret>C {} }"));
        // the imported name hides a class of an enclosing scope
        assertEquals("N.C", resolvedClass("class C {} " + n + "function g() { use N.C; class D : <caret>C {} }"));
        assertEquals("C", resolvedClass("class C {} " + n + "function g() { use N.C; } class D : <caret>C {}"));
        // the members of the super class are inherited
        PsiElement f = resolveAtCaret(n + "use N.C; class D : C { public: function g() { return <caret>f(); } }");
        assertInstanceOf(f, TscriptFunctionDeclaration.class);
        assertEquals("f", ((TscriptFunctionDeclaration) f).getName());
    }

    public void testSuperClassImportedByNestedNamespace() {
        PsiElement target = resolveAtCaret("namespace N { namespace M { class C {} } } use N.M; class D : <caret>M.C {}");
        assertInstanceOf(target, TscriptNamespaceDeclaration.class);
        assertEquals("M.C", resolvedClass("namespace N { namespace M { class C {} } } use N.M; class D : M.<caret>C {}"));
    }

    public void testSuperClassOnlySeesUseDirectivesBeforeTheClass() {
        // as in the compiler and the reference implementation (other names see all top level directives)
        assertNull(resolvedClass("namespace N { class C {} } class D : <caret>C {} use N.C;"));
        assertNull(resolvedClass("namespace N { class C {} } namespace S { class D : <caret>C {} use N.C; }"));
        assertNull(resolvedClass("namespace N { class C {} } function g() { class D : <caret>C {} use N.C; }"));
        assertNotNull(resolveAtCaret("namespace N { class C {} } class D { public: function f() { return <caret>C(); } } use N.C;"));
        // the directives of included files do not count
        myFixture.addFileToProject("lib/uses.tscript", "use N.C;");
        assertNull(resolvedClass("namespace N { class C {} } include \"lib/uses.tscript\"; class D : <caret>C {}"));
    }

    public void testUseInNamespaceAppliesToTheNamespace() {
        PsiElement target = resolveAtCaret("namespace S { function f() { return <caret>cos(0); } use namespace math; }");
        assertEmpty(PsiTreeUtil.findChildrenOfType(myFixture.getFile(), PsiErrorElement.class));
        assertInstanceOf(target, TscriptFunctionDeclaration.class);
        assertEquals("cos", ((TscriptFunctionDeclaration) target).getName());
        assertNull(resolveAtCaret("namespace S { use namespace math; } function f() { return <caret>cos(0); }"));
    }

    public void testNamesInStatementsOfNamespaces() {
        PsiElement target = resolveAtCaret("namespace N { var a = 1; for var i in 0:3 do <caret>a += i; }");
        assertInstanceOf(target, TscriptVariable.class);
        assertEquals("a", ((TscriptVariable) target).getName());
        target = resolveAtCaret("namespace N { var a = 1; for var i in 0:3 do a += <caret>i; }");
        assertTrue(((TscriptVariable) target).isLoopVariable());
        // the loop variable is no member of the namespace
        assertNull(resolveAtCaret("namespace N { for var i in 0:3 do print(i); } print(N.<caret>i);"));
        target = resolveAtCaret("var g = 1; namespace N { print(<caret>g); }");
        assertInstanceOf(target, TscriptVariable.class);
    }

    public void testBuiltinNamespaces() {
        PsiElement target = resolveAtCaret("print(math.sq<caret>rt(2));");
        assertInstanceOf(target, TscriptFunctionDeclaration.class);
        target = resolveAtCaret("canvas.setLine<caret>Color(1, 0, 0);");
        assertEquals("setLineColor", ((TscriptFunctionDeclaration) target).getName());
        target = resolveAtCaret("var b = canvas.Bit<caret>map(10, 10);");
        assertInstanceOf(target, TscriptClassDeclaration.class);
        // the namespace 'internal' of the prelude is no builtin
        assertNull(resolveAtCaret("print(inter<caret>nal);"));
    }

    public void testInclude() {
        myFixture.addFileToProject("lib/util.tscript", "function twice(x) { return 2 * x; }");
        PsiElement target = resolveAtCaret("include \"lib/util.tscript\";\nprint(<caret>twice(2));");
        assertInstanceOf(target, TscriptFunctionDeclaration.class);
        assertEquals("util.tscript", target.getContainingFile().getName());
    }

    public void testIncludeReferencesTheFile() {
        myFixture.addFileToProject("lib/util.tscript", "function twice(x) { return 2 * x; }");
        myFixture.configureByText("main.tscript", "include \"lib/u<caret>til.tscript\";");
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        assertInstanceOf(reference.resolve(), TscriptFile.class);
    }

    public void testValidEscapes() {
        myFixture.configureByText("test.tscript", "print(\"\\r\\f\\/\\u0041\\\\\\\"\");");
        myFixture.checkHighlighting();
    }

    public void testInvalidEscapes() {
        myFixture.configureByText("test.tscript", "print(\"<error descr=\"Invalid unicode escape sequence: \\u must be followed by four hexadecimal digits\">\\u00</error>g4\");");
        myFixture.checkHighlighting();
    }

    public void testInAsVariableName() {
        myFixture.configureByText("test.tscript", "var in = 3; print(in); for var x in [in] do print(x);");
        myFixture.checkHighlighting();
        Collection<TscriptVariable> variables = PsiTreeUtil.findChildrenOfType(myFixture.getFile(), TscriptVariable.class);
        assertEquals(2, variables.size());
    }
}
