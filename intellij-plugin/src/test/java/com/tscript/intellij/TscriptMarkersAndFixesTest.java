package com.tscript.intellij;

import com.intellij.codeInsight.daemon.GutterMark;
import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.psi.PsiElement;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.inspections.TscriptUnusedVariableInspection;
import com.tscript.intellij.psi.TscriptVariable;

import com.intellij.psi.util.PsiTreeUtil;
import java.util.List;
import java.util.stream.Collectors;

public class TscriptMarkersAndFixesTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.enableInspections(new TscriptUnusedVariableInspection(),
                new com.tscript.intellij.inspections.TscriptRedundantFieldInitializerInspection(),
                new com.tscript.intellij.inspections.TscriptUnreachableStatementInspection());
    }

    private List<String> gutterTooltips() {
        return myFixture.findAllGutters().stream()
                .map(GutterMark::getTooltipText)
                .filter(t -> t != null && !t.contains("Run"))
                .sorted()
                .collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ gutter icons

    public void testInheritanceMarkers() {
        myFixture.configureByText("shapes.tscript", """
                module shapes;
                abstract class Shape {
                public:
                    abstract function area();
                    function describe() { return "shape"; }
                    static function create() { return null; }
                }
                class Square : Shape {
                public:
                    overridden function area() { return 4; }
                    overridden function describe() { return "square"; }
                    static function create() { return Square(); }
                }
                class Cube : Square {
                public:
                    overridden function area() { return 24; }
                }
                """);
        assertEquals(List.of(
                "Implements method in 'Shape'",
                "Is implemented in 'Square', 'Cube'",
                "Is overridden in 'Cube'",
                "Is overridden in 'Square'",
                "Is subclassed by 'Cube'",
                "Is subclassed by 'Square', 'Cube'",
                "Overrides method in 'Shape'",
                "Overrides method in 'Square'"), gutterTooltips());
    }

    public void testSubclassInOtherFile() {
        myFixture.addFileToProject("sub.tscript", """
                module sub;
                import base;
                class Child : base.Parent {
                public:
                    overridden function hello() {}
                }
                """);
        myFixture.configureByText("base.tscript", """
                module base;
                class Parent {
                public:
                    function hello() {}
                }
                """);
        assertEquals(List.of("Is overridden in 'Child'", "Is subclassed by 'Child'"), gutterTooltips());
    }

    public void testRecursionMarkers() {
        myFixture.configureByText("rec.tscript", """
                module rec;
                function fact(n) {
                    if n <= 1 then return 1;
                    return n * fact(n - 1);
                }
                function notRecursive() {
                    var f = function() { return notRecursive(); };
                    return fact(3);
                }
                class Tree {
                public:
                    var children = [];
                    function size() {
                        var s = 1;
                        for var c in children do s += c.size();
                        return s + this.size();
                    }
                }
                """);
        assertEquals(List.of("Recursive call", "Recursive call"), gutterTooltips());
    }

    // ------------------------------------------------------------------ for loops without 'var'

    public void testForWithoutVarAssignsAnExistingVariable() {
        myFixture.configureByText("loop.tscript", """
                module loop;
                function f() {
                    var i = 0;
                    for i in 0:10 do print(i);
                    print(i);
                }
                """);
        // as in the reference implementation, 'for i in' assigns to the variable i declared before
        PsiElement element = myFixture.getFile().findElementAt(myFixture.getFile().getText().indexOf("i in"));
        assertInstanceOf(element.getParent(), com.tscript.intellij.psi.TscriptReferenceExpression.class);
        PsiElement target = ((com.tscript.intellij.psi.TscriptReferenceExpression) element.getParent()).resolveDeep();
        assertInstanceOf(target, TscriptVariable.class);
        assertFalse(((TscriptVariable) target).isLoopVariable());
        PsiElement in = myFixture.getFile().findElementAt(myFixture.getFile().getText().indexOf("in 0"));
        assertEquals(com.tscript.intellij.lexer.TscriptTokenTypes.IN, in.getNode().getElementType());
        myFixture.checkHighlighting();
    }

    // ------------------------------------------------------------------ quick fixes

    private void applyFix(String before, String fixName, String after) {
        myFixture.configureByText("fix.tscript", before);
        IntentionAction fix = myFixture.findSingleIntention(fixName);
        myFixture.launchAction(fix);
        myFixture.checkResult(after);
    }

    private List<String> redundantInitializers(String code) {
        myFixture.configureByText("fields.tscript", code);
        return myFixture.doHighlighting().stream().map(i -> i.getDescription())
                .filter(d -> d != null && d.startsWith("Initial value of field")).sorted().toList();
    }

    public void testFieldInitializerOverwrittenByTheConstructor() {
        applyFix("""
                class X {
                public:
                    var size = <caret>null, other = 1;
                    var kept = 2;
                    constructor(w) {
                        this.kept = kept + 1;
                        print(math.floor(w));
                        this.size = math.floor(w / 2);
                        other = this.size;
                    }
                }
                """, "Remove redundant initial value", """
                class X {
                public:
                    var size, other = 1;
                    var kept = 2;
                    constructor(w) {
                        this.kept = kept + 1;
                        print(math.floor(w));
                        this.size = math.floor(w / 2);
                        other = this.size;
                    }
                }
                """);
        // the type of the field comes from the constructor only
        TscriptVariable size = PsiTreeUtil.findChildrenOfType(myFixture.getFile(), TscriptVariable.class).stream()
                .filter(v -> "size".equals(v.getName())).findFirst().orElseThrow();
        assertEquals("Integer", com.tscript.intellij.types.TscriptTypeInference.typeOfVariable(size).getPresentableText());
    }

    public void testFieldInitializerThatMayBeSeenIsKept() {
        String[] constructors = {
                "if p then this.x = 2;",                 // not always assigned
                "foo(); this.x = 2;",                    // a method may read the field
                "this.foo(); this.x = 2;",
                "this.x = x + 1;",                       // reads the initial value
                "print(this.x); this.x = 2;",
                "register(this); this.x = 2;",           // passes 'this' on
                "unknown(); this.x = 2;",                // may be anything
                "return; this.x = 2;",
                "if p then return; this.x = 2;",
        };
        for (String body : constructors) {
            assertEquals(body, List.of(), redundantInitializers("""
                    class X {
                    public:
                        var x = 1;
                        constructor(p) { %s }
                        function foo() { print(x); }
                    }
                    function register(o) {}
                    """.formatted(body)));
        }
        assertEquals(List.of(), redundantInitializers("""
                class X { public: var x = f(); constructor() { this.x = 2; } }   # side effects
                class Y { public: static var s = 1; constructor() { s = 2; } }  # static
                class Z { public: var z = 1; }                                   # no constructor
                function f() { return 1; }
                """));
        assertEquals(List.of("Initial value of field 'e' is never used: the constructor always assigns the field"),
                redundantInitializers("""
                class X {
                public:
                    var e = 1, f = 1;
                    constructor() { var l = [1]; print(f, this.f); e = l; f = 2; }
                }
                """));
    }

    public void testStatementAfterJumpIsNeverExecuted() {
        myFixture.configureByText("unreachable.tscript", """
                function f(x) {
                    if x then return 1;
                    print("reached");
                    switch x then { case 1 do return 2; case 2 do print("case"); default print("default"); }
                    {
                        print("block");
                        return 3;
                        # a comment in between
                        print("first");
                        print("second");
                    }
                    return 4;
                    var y = 5;
                    function g() {}
                }
                function h() {
                    return 1;
                    function g() {}
                    print("after declaration");
                }
                function k(x) {
                    while true do {
                        if x then { break; print("after break"); }
                        continue;
                        print("after continue");
                    }
                    throw "error";
                    print("after throw");
                }
                """);
        assertEmpty(com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(myFixture.getFile(), com.intellij.psi.PsiErrorElement.class));
        List<String> unreachable = myFixture.doHighlighting().stream()
                .filter(i -> i.getDescription() != null && i.getDescription().startsWith("Statement is never executed"))
                .map(i -> myFixture.getEditor().getDocument().getText().substring(i.startOffset, i.endOffset)
                        + " | " + i.getDescription().replace("Statement is never executed ", ""))
                .toList();
        assertEquals(List.of(
                "print(\"first\"); | (it follows a return statement)",
                "var y = 5; | (it follows a return statement)",
                "print(\"after break\"); | (it follows a break statement)",
                "print(\"after continue\"); | (it follows a continue statement)",
                "print(\"after throw\"); | (it follows a throw statement)"), unreachable);
    }

    public void testVariablesTakenByClosuresAreUsed() {
        myFixture.configureByText("closures.tscript", """
                function f() {
                    var listeners = {"timer": []};
                    var unused = 1;
                    var shadowed = 1;
                    {
                        var other = 2;
                        g(function[listeners, other](e) { for var fun in listeners["timer"] do fun(e); return other; });
                    }
                    g(function[unused = 3]() { return unused; });
                    g(function(shadowed) { return function[shadowed]() { return shadowed; }; });
                }
                function g(x) { return x; }
                """);
        List<String> unused = myFixture.doHighlighting().stream().map(i -> i.getDescription())
                .filter(d -> d != null && d.endsWith("is never used")).sorted().toList();
        assertEquals(List.of("Variable 'shadowed' is never used", "Variable 'unused' is never used"), unused);
    }

    public void testRemoveLoopVariable() {
        applyFix("""
                function f() {
                    for var <caret>i in 0:10 do print("x");
                }
                """, "Remove unused loop variable", """
                function f() {
                    for 0:10 do print("x");
                }
                """);
    }

    public void testSafeDeleteVariable() {
        applyFix("""
                function f() {
                    print(1);
                    var <caret>x = 2 + 3;
                    print(2);
                }
                """, "Safe delete variable", """
                function f() {
                    print(1);
                    print(2);
                }
                """);
    }

    public void testSafeDeleteVariableKeepingSideEffects() {
        myFixture.configureByText("fix.tscript", """
                function g() { return 1; }
                function f() {
                    var <caret>x = g();
                    print(2);
                }
                """);
        List<String> fixes = myFixture.getAvailableIntentions().stream().map(IntentionAction::getText)
                .filter(t -> t.startsWith("Safe delete")).sorted().toList();
        assertEquals(List.of("Safe delete variable", "Safe delete variable, keeping the side effects of its initializer"), fixes);
        myFixture.launchAction(myFixture.findSingleIntention("Safe delete variable, keeping the side effects of its initializer"));
        myFixture.checkResult("""
                function g() { return 1; }
                function f() {
                    g();
                    print(2);
                }
                """);
    }

    public void testLambdaInitializerHasNoSideEffects() {
        myFixture.configureByText("fix.tscript", """
                function f() {
                    var <caret>x = function() { print(1); };
                }
                """);
        assertEmpty(myFixture.filterAvailableIntentions("Safe delete variable, keeping"));
    }

    public void testSafeDeleteOneOfSeveralVariables() {
        applyFix("""
                function f() {
                    var a = 1, <caret>b = 2, c = 3;
                    print(a + c);
                }
                """, "Safe delete variable", """
                function f() {
                    var a = 1, c = 3;
                    print(a + c);
                }
                """);
        applyFix("""
                function f() {
                    var a = 1, <caret>b = 2;
                    print(a);
                }
                """, "Safe delete variable", """
                function f() {
                    var a = 1;
                    print(a);
                }
                """);
    }
}
