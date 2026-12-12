package com.tscript.intellij;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.lookup.LookupElement;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiErrorElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.docs.TscriptDocumentationProvider;
import com.tscript.intellij.highlighting.TscriptColors;
import com.tscript.intellij.inspections.TscriptTypeCheckInspection;
import com.tscript.intellij.inspections.TscriptUnresolvedReferenceInspection;
import com.tscript.intellij.psi.*;
import com.tscript.intellij.types.TscriptTypeInference;
import com.tscript.intellij.web.TscriptWebModeSettings;

import java.util.List;

/** Type hints and the type analysis, operator functions, include completion, web-tscript mode and __main__. */
public class TscriptTypesAndModesTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.enableInspections(new TscriptTypeCheckInspection(), new TscriptUnresolvedReferenceInspection());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TscriptWebModeSettings.getInstance(getProject()).setEnabled(false);
        }
        finally {
            super.tearDown();
        }
    }

    private List<String> problems(String text) {
        myFixture.configureByText("test.tscript", text);
        return myFixture.doHighlighting().stream()
                .filter(info -> info.getSeverity().compareTo(HighlightSeverity.WEAK_WARNING) >= 0)
                .map(HighlightInfo::getDescription).filter(d -> d != null).toList();
    }

    private void assertProblem(String text, String expected) {
        List<String> problems = problems(text);
        assertTrue("expected '" + expected + "' in " + problems, problems.stream().anyMatch(p -> p.contains(expected)));
    }

    private void assertNoProblem(String text, String unexpected) {
        List<String> problems = problems(text);
        assertFalse("unexpected '" + unexpected + "' in " + problems, problems.stream().anyMatch(p -> p.contains(unexpected)));
    }

    private TscriptFunctionDeclaration function(String text, String name) {
        PsiFile file = myFixture.configureByText("test.tscript", text);
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class));
        for (TscriptFunctionDeclaration f : PsiTreeUtil.findChildrenOfType(file, TscriptFunctionDeclaration.class)) {
            if (name.equals(f.getName())) return f;
        }
        throw new AssertionError(name);
    }

    // ---------------------------------------------------------------- fields

    public void testFieldsOfUnknownTypeDoNotCheckMembers() {
        // assigned a parameter without hint in the constructor: Any
        assertNoProblem("""
                class X {
                    public: var x;
                    constructor(x) { this.x = x; }
                    function foo() { return x.bar(); }
                }
                """, "bar");
        // never assigned in the file: may be set from anywhere, Any
        assertNoProblem("""
                class X {
                    public: var x;
                    function foo() { return x.bar(); }
                }
                """, "bar");
    }

    public void testFieldTypeComesFromTheConstructorAssignment() {
        String code = """
                class X {
                    public: var x;
                    constructor(x) { this.x = 2; }
                    function foo() { return x; }
                    function bar() { return x.baz(); }
                }
                """;
        TscriptFunctionDeclaration foo = function(code, "foo");
        assertEquals("Integer", TscriptTypeInference.inferredResultType(foo).getPresentableText());
        assertProblem(code, "Can not find member 'baz'");
        // assigned in the constructor and in a method: the union of both
        TscriptFunctionDeclaration get = function("""
                class X {
                    public: var x;
                    constructor() { this.x = 2; }
                    function set() { x = "s"; }
                    function get() { return x; }
                }
                """, "get");
        assertEquals("Integer | String", TscriptTypeInference.inferredResultType(get).getPresentableText());
        // with an initializer the initial value counts, too (unless the constructor always overwrites it)
        TscriptFunctionDeclaration init = function("""
                class X {
                    public: var x = null;
                    constructor(p) { if p then this.x = 2; }
                    function get() { return x; }
                }
                """, "get");
        assertEquals("Null | Integer", TscriptTypeInference.inferredResultType(init).getPresentableText());
    }

    // ---------------------------------------------------------------- flow analysis

    private String result(String code, String name) {
        return TscriptTypeInference.inferredResultType(function(code, name)).getPresentableText();
    }

    public void testNullChecksNarrowTypes() {
        assertEquals("String | Integer", result("""
                function f(x: String | Null) { if x != null then return x; return 1; }
                """, "f"));
        // early exit
        assertEquals("Integer | String", result("""
                function f(x: String | Null) { if x == null then return 1; return x; }
                """, "f"));
        // not, and, or
        assertEquals("String | Integer", result("""
                function f(x: String | Null) { if not (x == null) and x.size() > 0 then return x; return 0; }
                """, "f"));
        assertEquals("Integer | String", result("""
                function f(x: String | Null) { if x == null or x.size() == 0 then return 0; return x; }
                """, "f"));
        // the right operand of 'and'/'or' is narrowed, too: no warning for x.size()
        assertNoProblem("""
                function f(x: String | Null) { return x != null and x.size() > 0; }
                function g(x: String | Null) { return x == null or x.size() > 0; }
                """, "Can not find member");
    }

    public void testTypeChecksNarrowTypes() {
        assertEquals("String | Null", result("""
                function f(x) { if x typeof String then return x; return null; }
                """, "f"));
        assertEquals("Integer | String", result("""
                function f(x) { if Type(x) == Integer then return x; return "s"; }
                """, "f"));
        assertEquals("Integer | String", result("""
                function f(x) { if Integer == Type(x) then return x; return "s"; }
                """, "f"));
        assertEquals("Real | String", result("""
                function f(x: Integer | Real) { if Type(x) != Integer then return x; return "s"; }
                """, "f"));
        // subclasses: 'typeof' matches them, Type(x) == C only C itself
        assertEquals("B", result("""
                class A {} class B : A {}
                function f(x: A) { if x typeof B then return x; return B(); }
                """, "f"));
        // members of the narrowed type are found
        assertNoProblem("""
                class A { public: function a() {} }
                function f(x) { if x typeof A then x.a(); }
                """, "Can not find member");
    }

    public void testAssignmentsChangeTheTypeFromThereOn() {
        assertEquals("String", result("""
                function f() { var a = 1; print(a); a = "s"; return a; }
                """, "f"));
        assertEquals("Null | Integer", result("""
                function f() { var a = null; for var i in 0:3 do a = i; return a; }
                """, "f"));
        assertEquals("Integer | String", result("""
                function f(c) { var a = 1; while c do { if c then break; a = "s"; } return a; }
                """, "f"));
        assertEquals("Integer | String", result("""
                function f(c) { var a = 1; try { a = "s"; f(c); } catch var e do return a; return 2; }
                """, "f"));
    }

    public void testNullGuardsSkipTheParameterMemberCheck() {
        String types = "class T { public: var type = 1; }\n";
        assertNoProblem(types + """
                function g(h = null) { if h != null then print(h.type); }
                g(null); g(T());
                """, "has no member");
        assertNoProblem(types + """
                function g(h) { if h == null then return; print(h.type); }
                g(null);
                """, "has no member");
        assertProblem(types + """
                function g(h) { print(h.type); }
                g(null);
                """, "Type 'Null' has no member 'type'");
        // a value that gets through the check is still checked
        assertProblem(types + """
                function g(h) { if h != null then print(h.kind); }
                g(T());
                """, "Type 'T' has no member 'kind'");
    }

    public void testAlternativeTypeChecksAreKeptApart() {
        String shapes = """
                class Circle { public: function getRadius() { return 1; } }
                class Rectangle { public: function getSize() { return 1; } }
                class Polygon { public: function getSize() { return 1; } }
                class Line { }
                function inter(s1, s2) {
                    if Type(s1) == Circle and Type(s2) == Circle then return s1.getRadius() + s2.getRadius();
                    else if (Type(s1) == Rectangle or Type(s1) == Polygon) and Type(s2) == Circle then return s2.getRadius();
                    else if Type(s1) == Circle and (Type(s2) == Rectangle or Type(s2) == Polygon) then return inter(s2, s1);
                    else if (Type(s1) == Rectangle or Type(s1) == Polygon) and (Type(s2) == Rectangle or Type(s2) == Polygon) then
                        return s2.getSize();
                    return false;
                }
                """;
        assertNoProblem(shapes + "inter(Circle(), Rectangle()); inter(Polygon(), Circle());\n", "has no member");
        // getSize is used on s2 only for rectangles and polygons
        assertNoProblem(shapes + "inter(Rectangle(), Line());\n", "has no member");
        assertEquals("Rectangle | Polygon", result("""
                class Rectangle {} class Polygon {}
                function f(x) { if Type(x) == Rectangle or Type(x) == Polygon then return x; return Rectangle(); }
                """, "f"));
    }

    // ---------------------------------------------------------------- syntax

    public void testTypeHintsParse() {
        PsiFile file = myFixture.configureByText("test.tscript", """
                class A {
                public:
                    var v: Integer | Null;
                    native function n(x: String): Boolean;
                    operator function __str__(): String { return "A"; }
                }
                function f(x: Integer | threading.Thread | null, y: Any = 1): Real | Integer { return 1; }
                var g = function[c: Integer = 1](x: Integer): Integer { return x; };
                native class C {
                public:
                    native var count;
                    native constructor(start = 0);
                }
                """);
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class));
        TscriptFunctionDeclaration f = PsiTreeUtil.findChildrenOfType(file, TscriptFunctionDeclaration.class).stream()
                .filter(fn -> "f".equals(fn.getName())).findFirst().orElseThrow();
        assertEquals("Integer | threading.Thread | null", f.getParameters().get(0).getTypeHint().getPresentableText());
        assertEquals("Real | Integer", f.getReturnTypeHint().getPresentableText());
        assertNull(f.getParameters().get(1).getTypeHint() == null ? "missing" : null);
    }

    // ---------------------------------------------------------------- inference

    public void testInferredResultTypes() {
        String code = """
                function a(x: Integer) { if x > 0 then return x; }
                function b() { return "s"; }
                function c(x) { return x; }
                function d() { }
                function e(x: Integer) { if x > 0 then return 1; else return 2.5; }
                function f() { return b().size(); }
                class P { }
                function g() { return P(); }
                function h(x: Integer) { return x / 2; }
                """;
        assertEquals("Integer | Null", TscriptTypeInference.inferredResultText(function(code, "a")));
        assertEquals("String", TscriptTypeInference.inferredResultText(function(code, "b")));
        assertEquals("Any", TscriptTypeInference.inferredResultText(function(code, "c")));
        assertEquals("Null", TscriptTypeInference.inferredResultText(function(code, "d")));
        assertEquals("Integer | Real", TscriptTypeInference.inferredResultText(function(code, "e")));
        assertEquals("Integer", TscriptTypeInference.inferredResultText(function(code, "f")));
        assertEquals("P", TscriptTypeInference.inferredResultText(function(code, "g")));
        assertEquals("Real", TscriptTypeInference.inferredResultText(function(code, "h")));
    }

    public void testArgumentTypeMismatch() {
        assertProblem("function f(x: Integer) {} f(\"a\");", "Expected type 'Integer' for parameter 'x', got 'String'");
        assertNoProblem("function f(x: Real | Null) {} f(1); f(null); f(2.5);", "Expected type");
        assertNoProblem("function f(x: Integer) {} function g(y) { f(y); }", "Expected type");
    }

    public void testMembersUsedOnParameters() {
        assertProblem("""
                class A { public: function run() {} }
                class B { }
                function start(task) { task.run(); }
                start(A());
                start(B());
                """, "Type 'B' has no member 'run' (used on parameter 'task' of 'start')");
        assertNoProblem("""
                class A { public: function run() {} }
                class C : A { }
                function start(task) { task.run(); }
                start(C());
                """, "has no member");
    }

    public void testBuiltinParameterHints() {
        assertProblem("math.sqrt(\"x\");", "Expected type 'Integer | Real' for parameter 'x', got 'String'");
        assertProblem("var a = [1]; a.insert(\"0\", 2);", "Expected type 'Integer' for parameter 'position', got 'String'");
        assertNoProblem("math.sqrt(2); math.sqrt(2.5); print([1]); var a = [3, 1]; a.sort(); a.push(\"x\");", "Expected type");
    }

    public void testPreludeDocumentationIsBlockCommentsRenderedByDefault() {
        com.tscript.intellij.psi.TscriptFile prelude = com.tscript.intellij.resolve.TscriptBuiltins.getFile(getProject());
        assertNotNull(prelude);
        assertFalse(prelude.getText().lines().anyMatch(line -> line.strip().startsWith("# ")));
        var comments = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(prelude, com.tscript.intellij.psi.TscriptDocComment.class);
        assertTrue(comments.size() > 100);

        myFixture.openFileInEditor(prelude.getVirtualFile());
        var editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject()).getSelectedTextEditor();
        assertNotNull(editor);
        new com.tscript.intellij.docs.TscriptPreludeDocRenderer().editorCreated(
                new com.intellij.openapi.editor.event.EditorFactoryEvent(com.intellij.openapi.editor.EditorFactory.getInstance(), editor));
        assertTrue(com.intellij.codeInsight.documentation.render.DocRenderManager.isDocRenderingEnabled(editor));
    }

    public void testHintedParametersAreCheckedOnlyByTheirHint() {
        String code = """
                class Bits {
                public:
                    constructor(value: Integer | Bits = 0) { value.getValue(); }
                    function getValue() { return 1; }
                }
                Bits(5);
                Bits(Bits());
                """;
        assertNoProblem(code, "has no member");
        assertNoProblem(code, "Expected type");
        assertProblem(code + "Bits(\"x\");", "Expected type 'Integer | Bits' for parameter 'value', got 'String'");
    }

    public void testResultAndVariableHints() {
        assertProblem("function f(): Integer { return \"x\"; }", "Expected result type 'Integer', got 'String'");
        assertProblem("var v: String = 3;", "Expected type 'String', got 'Integer'");
        assertProblem("var v: String = \"a\"; v = 3;", "Expected type 'String', got 'Integer'");
        assertNoProblem("var v: Any = 3; var w: Integer | Null = null;", "Expected");
    }

    public void testHintsHelpResolvingMembers() {
        assertNoProblem("""
                class A { public: function run() {} }
                function f(a: A | Null) { a.run(); }
                """, "Can not find");
        assertProblem("""
                class A { public: function run() {} }
                function f(a: A) { a.walk(); }
                """, "Can not find member 'walk'");
        assertNoProblem("function f(x: Any) {}", "Unknown type");
        assertProblem("function f(x: Unknown) {}", "Unknown type 'Unknown'");
    }

    public void testInferredTypeInDocumentation() {
        TscriptFunctionDeclaration f = function("function size(s: String) { return s.size(); }", "size");
        String doc = new TscriptDocumentationProvider().generateDoc(f, null);
        String text = doc.replaceAll("<[^>]+>", "").replace("&#32;", " ");
        assertTrue(text, text.contains("function size(s: String): Integer"));
    }

    public void testVariableTypesInDocumentation() {
        PsiFile file = myFixture.configureByText("test.tscript", """
                class X {
                    public: var x; var y; var h: String | Null;
                    constructor(p) { this.x = 2; this.y = p; }
                }
                function f() { var local = "s"; var n; return local; }
                """);
        java.util.Map<String, String> docs = new java.util.HashMap<>();
        java.util.Map<String, String> hovers = new java.util.HashMap<>();
        TscriptDocumentationProvider provider = new TscriptDocumentationProvider();
        for (TscriptVariable v : PsiTreeUtil.findChildrenOfType(file, TscriptVariable.class)) {
            docs.put(v.getName(), provider.generateDoc(v, null).replaceAll("<[^>]+>", "").replace("&#32;", " "));
            hovers.put(v.getName(), provider.getQuickNavigateInfo(v, null).replaceAll("<[^>]+>", "").replace("&#32;", " "));
        }
        assertTrue(docs.get("x"), docs.get("x").contains("public var x: Integer"));
        assertTrue(hovers.get("x"), hovers.get("x").contains("public var x: Integer"));
        assertTrue(docs.get("y"), docs.get("y").contains("var y: Any"));
        assertTrue(docs.get("h"), docs.get("h").contains("var h: String | Null"));
        assertTrue(docs.get("local"), docs.get("local").contains("var local: String = \"s\""));
        assertTrue(hovers.get("n"), hovers.get("n").contains("var n: Null"));
    }

    // ---------------------------------------------------------------- colors

    private TextAttributesKey keyAt(String text, String marker) {
        myFixture.configureByText("test.tscript", text);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        int offset = myFixture.getEditor().getDocument().getText().indexOf(marker);
        return infos.stream().filter(i -> i.startOffset == offset && i.forcedTextAttributesKey != null)
                .map(i -> i.forcedTextAttributesKey).findFirst().orElse(null);
    }

    private List<TextAttributesKey> keysAt(String text, String marker) {
        myFixture.configureByText("test.tscript", text);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        int offset = myFixture.getEditor().getDocument().getText().indexOf(marker);
        return infos.stream().filter(i -> i.startOffset == offset && i.forcedTextAttributesKey != null)
                .map(i -> i.forcedTextAttributesKey).toList();
    }

    public void testInIsAKeywordOnlyInForLoops() {
        assertEquals(TscriptColors.KEYWORD, keyAt("for var x in [1, 2] do print(x);", "in ["));
        assertEquals(TscriptColors.KEYWORD, keyAt("var x; for x in [1, 2] do print(x);", "in ["));
        // elsewhere 'in' is an ordinary name
        assertNotSame(TscriptColors.KEYWORD, keyAt("var in = 3; print(in);", "in ="));
        assertEmpty(problems("var in = 3; print(in); for var x in [in] do print(x);"));
    }

    public void testOperatorFunctionsAreColored() {
        String code = "class A { public: operator function __str__() { return \"\"; } }\nvar s = A().__str__();";
        assertEquals(TscriptColors.OPERATOR_FUNCTION, keyAt(code, "__str__()"));
        assertEquals(TscriptColors.OPERATOR_FUNCTION, keyAt(code, "__str__();"));
    }

    public void testOnlyTopLevelPreludeFunctionsAreBuiltins() {
        assertEquals(TscriptColors.BUILTIN_FUNCTION, keyAt("print(1);", "print"));
        assertNotSame(TscriptColors.BUILTIN_FUNCTION, keyAt("var x = math.sqrt(2);", "sqrt"));
    }

    // ---------------------------------------------------------------- include

    public void testIncludeCompletion() {
        myFixture.addFileToProject("lib/util.tscript", "function helper() {}");
        myFixture.configureByText("main.tscript", "include \"li<caret>\";");
        LookupElement[] elements = myFixture.completeBasic();
        if (elements != null) {
            assertTrue(java.util.Arrays.stream(elements).anyMatch(e -> e.getLookupString().equals("lib/util.tscript")));
        }
        else {
            assertTrue(myFixture.getEditor().getDocument().getText(), myFixture.getEditor().getDocument().getText().contains("lib/util.tscript"));
        }
    }

    public void testIncludeKeywordIsCompleted() {
        myFixture.configureByText("main.tscript", "inc<caret>");
        myFixture.completeBasic();
        List<String> strings = myFixture.getLookupElementStrings();
        assertTrue(String.valueOf(strings), strings == null || strings.contains("include"));
        if (strings == null) assertTrue(myFixture.getEditor().getDocument().getText().startsWith("include"));
    }

    // ---------------------------------------------------------------- web mode

    public void testWebModeMarksUnsupportedFeatures() {
        TscriptWebModeSettings.getInstance(getProject()).setEnabled(true);
        List<String> problems = problems("""
                const c = 0x10;
                enum E { A }
                function f(x: Integer) { return x << 1; }
                var d = {a: 1, "b": 2};
                """);
        for (String expected : List.of("constants", "binary, octal and hexadecimal literals", "enums", "type hints",
                "shift operators", "is the string key \"a\"")) {
            assertTrue("expected '" + expected + "' in " + problems, problems.stream().anyMatch(p -> p.contains(expected)));
        }
        assertTrue(keysAt("var a = 1; var d = {a: 1};", "a: 1").contains(TscriptColors.WEB_DICTIONARY_KEY));

        TscriptWebModeSettings.getInstance(getProject()).setWarnUnquotedKeys(false);
        try {
            assertNoProblem("var a = 1; var d = {a: 1};", "string key");
        }
        finally {
            TscriptWebModeSettings.getInstance(getProject()).setWarnUnquotedKeys(true);
        }
    }

    public void testUnquotedKeyWithoutVariableInWebMode() {
        String code = "var x = {a: \"\"};";
        // the key 'a' is a variable reference here: unknown without web mode
        List<String> off = problems(code);
        assertTrue(off.toString(), off.stream().anyMatch(p -> p.toLowerCase().contains("find symbol 'a'")));

        TscriptWebModeSettings.getInstance(getProject()).setEnabled(true);
        List<String> problems = problems(code);
        assertFalse(problems.toString(), problems.stream().anyMatch(p -> p.toLowerCase().contains("find")));
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("is the string key \"a\"")));
        assertTrue(keysAt(code, "a: ").contains(TscriptColors.WEB_DICTIONARY_KEY));
        assertFalse(keysAt(code, "a: ").contains(TscriptColors.GLOBAL_VARIABLE));
    }

    public void testUninitializedVariablesInLists() {
        List<String> problems = problems("""
                var a, b = 2;
                class Shape { }
                class Rectangle : Shape {
                private:
                    var w, h;
                public:
                    function area() { return w * h; }
                }
                print(a);
                """);
        assertEmpty(problems.stream().filter(p -> !p.contains("never")  && !p.contains("unused") && !p.contains("Unused")).toList());
    }

    private PsiElement superTarget(String code) {
        myFixture.configureByText("test.tscript", code);
        var reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull(reference);
        return reference.resolve();
    }

    public void testSuperConstructorCallLinksToTheDirectSuperClass() {
        PsiElement constructor = superTarget("""
                class A { public: constructor(x) {} }
                class B : A { public: constructor() : su<caret>per(1) {} }
                """);
        assertInstanceOf(constructor, com.tscript.intellij.psi.TscriptConstructorDeclaration.class);
        assertEquals("A", ((com.tscript.intellij.psi.TscriptClassDeclaration) com.tscript.intellij.psi.TscriptMember.getContainingClass(constructor)).getName());

        // B declares no constructor: the class B, not the constructor of A further up
        PsiElement cls = superTarget("""
                class A { public: constructor(x) {} }
                class B : A { }
                class C : B { public: constructor() : su<caret>per(1) {} }
                """);
        assertInstanceOf(cls, com.tscript.intellij.psi.TscriptClassDeclaration.class);
        assertEquals("B", ((com.tscript.intellij.psi.TscriptClassDeclaration) cls).getName());
    }

    public void testConstructorLinksToItsInvocations() {
        myFixture.configureByText("main.tscript", """
                class A { public: con<caret>structor(x) {} }
                class B : A { public: constructor() : super(1) {} }
                class C : B { public: constructor() : super() {} }
                class D : A { }
                var a = A(1);
                function f() { return A(2); }
                var t = A;
                var b = B();
                """);
        PsiElement source = myFixture.getFile().findElementAt(myFixture.getCaretOffset());
        PsiElement[] targets = new com.tscript.intellij.navigation.TscriptConstructorUsagesHandler()
                .getGotoDeclarationTargets(source, myFixture.getCaretOffset(), myFixture.getEditor());
        assertNotNull(targets);
        List<String> texts = new java.util.ArrayList<>();
        for (PsiElement target : targets) texts.add(target.getText());
        // super() of B (not of C, which calls B's constructor), A(1) and A(2); not the reference 't = A'
        assertEquals(List.of(": super(1)", "A(1)", "A(2)"), texts);
    }

    public void testWebModeIsOffByDefault() {
        assertNoProblem("const c = 0x10; enum E { A }", "web-tscript");
    }

    // ---------------------------------------------------------------- __main__

    public void testStatementsBesideMainAreNotExecuted() {
        List<String> problems = problems("""
                var g = 5;
                var h;
                print("top");
                function __main__() { print(g); }
                """);
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("The initializer is not executed")));
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("The statement is not executed")));
        assertNoProblem("var g = 5; print(g);", "not executed");
    }
}
