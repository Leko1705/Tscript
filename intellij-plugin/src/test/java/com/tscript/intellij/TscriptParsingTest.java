package com.tscript.intellij;

import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.psi.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class TscriptParsingTest extends BasePlatformTestCase {

    private PsiFile parse(String text) {
        return myFixture.configureByText("test.tscript", text);
    }

    private static List<String> errors(PsiFile file) {
        List<String> result = new ArrayList<>();
        for (PsiErrorElement error : PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class)) {
            result.add(error.getErrorDescription() + " at " + error.getTextRange().getStartOffset());
        }
        return result;
    }

    /** Every Tscript file of the repository (all accepted by the compiler) must parse without errors. */
    public void testRepositorySourcesParseWithoutErrors() throws IOException {
        List<Path> sources = TscriptTestUtil.repositorySources();
        assertTrue("expected Tscript sources in the repository", sources.size() > 10);
        for (Path source : sources) {
            PsiFile file = myFixture.configureByText(source.getFileName().toString(), Files.readString(source, StandardCharsets.UTF_8));
            assertEmpty(source.toString(), errors(file));
        }
    }

    public void testLanguageFeatures() {
        PsiFile file = parse("""

                import utils;
                import utils.hello;
                from utils import hello;
                abstract class A : base.B {
                public:
                    static const X = 1, Y;
                    constructor(x, const y = 2) : super(x, named = y) { this.x = x; }
                    abstract function f;
                    native function g(a, b = 1);
                    overridden function h() { return super.h() + X; }
                private:
                    var x;
                    enum E { ONE, TWO }
                    namespace N { function k() {} }
                }
                namespace math { const E = 2.7; function abs(x) { if x > 0 then return x; else return -x; } }
                enum Color { RED, GREEN }
                function __main__() {
                    var f = function [k = 2, m](x) { return x * k; };
                    for var i in 0:10 do print(i);
                    for x in [1, 2] do ;
                    while not done do { break; }
                    do x += 1; while x < 10;
                    switch x then { case 1 do print("one"); case 2 do { break; } default print("other"); }
                    try throw "e"; catch var e do print(e);
                    var d = {1: true, null: "text", "k": [1, 2]};
                    if x typeof String then print(typeof x);
                    x = a.b.c(1)[2].d;
                    y = 1 << 2 >> 1 >>> 0 ^ 2 // 3 % 4;
                    use math;
                    from math use abs;
                }
                """);
        assertEmpty(errors(file));
        TscriptFile tscriptFile = (TscriptFile) file;
        assertEquals(TscriptFile.withoutExtension(file.getName()), tscriptFile.getModuleName());
        assertEquals(3, tscriptFile.getImports().size());
        TscriptClassDeclaration a = PsiTreeUtil.findChildOfType(file, TscriptClassDeclaration.class);
        assertNotNull(a);
        assertTrue(a.isAbstract());
        assertEquals("base.B", a.getSuperClassReference().getText());
        assertNotNull(a.getConstructor());
        assertEquals(2, a.getConstructor().getParameters().size());
        List<String> members = a.getMembers().stream().map(TscriptNamedElement::getName).toList();
        assertEquals(List.of("X", "Y", "f", "g", "h", "x", "E", "N"), members);
        TscriptFunctionDeclaration f = (TscriptFunctionDeclaration) a.getMembers().get(2);
        assertTrue(f.isAbstract());
        assertEquals(TscriptVisibility.PUBLIC, TscriptMember.getVisibility(f));
        assertEquals(TscriptVisibility.PRIVATE, TscriptMember.getVisibility(a.getMembers().get(5)));
        assertTrue(TscriptMember.isStatic(a.getMembers().get(0)));

        TscriptLambdaExpression lambda = PsiTreeUtil.findChildOfType(file, TscriptLambdaExpression.class);
        assertEquals(2, lambda.getClosures().size());
        assertEquals(1, lambda.getParameters().size());
    }

    public void testPrecedenceMatchesCompiler() {
        PsiFile file = parse("x = a + b * c ^ d == e and f;");
        TscriptPsiElement statement = PsiTreeUtil.findChildOfType(file, TscriptPsiElement.class);
        // assignment is the root: (x = (((a + (b * (c ^ d))) == e) and f))
        assertEquals("x = a + b * c ^ d == e and f", statement.getFirstChild().getText());
        TscriptPsiElement assignment = (TscriptPsiElement) statement.getFirstChild();
        assertEquals("ASSIGN_EXPR", assignment.getElementType().toString());
        PsiFileStructure.assertStructure(assignment, "a + b * c ^ d == e and f", "a + b * c ^ d == e", "a + b * c ^ d", "b * c ^ d", "c ^ d");
    }

    /** As in the compiler, a namespace can contain statements (they run when it is initialized). */
    public void testStatementsInNamespaces() {
        PsiFile file = parse("""
                namespace N {
                    var a = 1;
                    for var i in 0:3 do a += i;
                    print(a);
                    if a > 3 then { a = 3; } else a = 0;
                    use namespace math;
                    function f() { return a; }
                    { var local = 2; }
                    try { a = f(); } catch var e do print(e);
                }
                """);
        assertEmpty(errors(file));
        TscriptNamespaceDeclaration namespace = PsiTreeUtil.findChildOfType(file, TscriptNamespaceDeclaration.class);
        // only the declarations directly in the body are members (not loop, block or catch variables)
        List<String> members = new ArrayList<>();
        for (TscriptNamedElement member : namespace.getMembers()) members.add(member.getName());
        assertEquals(List.of("a", "f"), members);
        // a member declaration after a statement
        assertEmpty(errors(parse("namespace N { print(1); function g() {} var b; class C {} }")));
    }

    public void testErrorRecovery() {
        PsiFile file = parse("""
                function f( {
                    var x = ;
                    if x then
                }
                class A { public: var ; function g() { return 1 } }
                print("still parsed");
                """);
        assertNotEmpty(errors(file));
        Collection<TscriptReferenceExpression> refs = PsiTreeUtil.findChildrenOfType(file, TscriptReferenceExpression.class);
        assertTrue(refs.stream().anyMatch(r -> "print".equals(r.getReferenceName())));
    }

    /** Helper that checks the nesting of binary expressions. */
    private static final class PsiFileStructure {
        static void assertStructure(TscriptPsiElement root, String... nested) {
            List<String> texts = new ArrayList<>();
            for (TscriptPsiElement element : PsiTreeUtil.findChildrenOfType(root, TscriptPsiElement.class)) {
                if (element.getElementType().toString().equals("BINARY_EXPR")) texts.add(element.getText());
            }
            assertEquals(List.of(nested), texts);
        }
    }
}
