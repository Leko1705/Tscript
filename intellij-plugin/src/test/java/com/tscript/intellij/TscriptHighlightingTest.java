package com.tscript.intellij;

import com.intellij.psi.util.PsiTreeUtil;
import com.tscript.intellij.psi.TscriptFile;
import com.tscript.intellij.resolve.TscriptBuiltins;
import com.tscript.runtime.tni.Prelude;
import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.inspections.TscriptMissingModuleInspection;
import com.tscript.intellij.inspections.TscriptUnresolvedReferenceInspection;
import com.tscript.intellij.inspections.TscriptUnusedVariableInspection;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class TscriptHighlightingTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.enableInspections(new TscriptUnresolvedReferenceInspection(), new TscriptUnusedVariableInspection(),
                new TscriptMissingModuleInspection());
    }

    private List<String> problems(String text, HighlightSeverity minimum) {
        return problems("test.tscript", text, minimum);
    }

    private List<String> problems(String path, String text, HighlightSeverity minimum) {
        if (path.contains("/")) myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject(path, text).getVirtualFile());
        else myFixture.configureByText(path, text);
        return myFixture.doHighlighting().stream()
                .filter(info -> info.getSeverity().compareTo(minimum) >= 0)
                .map(HighlightInfo::getDescription)
                .filter(d -> d != null)
                .toList();
    }

    private void assertProblem(String text, String expected) {
        List<String> problems = problems(text, HighlightSeverity.WEAK_WARNING);
        assertTrue("expected '" + expected + "' in " + problems, problems.stream().anyMatch(p -> p.contains(expected)));
    }

    /** No false positives: the sources of the repository are valid Tscript. */
    public void testFromImportOfSeveralNamesAndUnsignedShift() {
        myFixture.addFileToProject("helpers.tscript", "function triple(x) { return 3 * x; }\nfunction twice(x) { return 2 * x; }");
        assertEmpty(problems("from helpers import triple, twice;\nvar x = triple(twice(-8)) >>> 1;\nx >>>= 2;\nprint(x);", HighlightSeverity.WARNING));
        assertProblem("from helpers import triple, nothing;", "nothing");
        assertProblem("from helpers import triple, ;", "Identifier expected");
    }

    public void testRepositorySourcesHaveNoErrors() throws IOException {
        // the modules of the tdk import each other: they are checked as modules of the project
        Path tdk = TscriptTestUtil.repositoryRoot().toPath().resolve("tdk");
        java.util.Map<Path, com.intellij.psi.PsiFile> tdkModules = new java.util.HashMap<>();
        for (Path source : TscriptTestUtil.repositorySources()) {
            if (source.getParent().equals(tdk)) {
                tdkModules.put(source, myFixture.addFileToProject(source.getFileName().toString(), Files.readString(source, StandardCharsets.UTF_8)));
            }
        }
        int n = 0;
        for (Path source : TscriptTestUtil.repositorySources()) {
            if (tdkModules.containsKey(source)) {
                myFixture.configureFromExistingVirtualFile(tdkModules.get(source).getVirtualFile());
                List<String> errors = myFixture.doHighlighting().stream()
                        .filter(info -> info.getSeverity().compareTo(HighlightSeverity.ERROR) >= 0)
                        .map(HighlightInfo::getDescription)
                        .toList();
                assertEmpty(source.toString(), errors);
                continue;
            }
            // the prelude keeps its path: native classes are only allowed there
            String path = source.endsWith(Prelude.RESOURCE) ? Prelude.RESOURCE : "test.tscript";
            String text = Files.readString(source, StandardCharsets.UTF_8);
            java.util.regex.Matcher include = java.util.regex.Pattern.compile("^include\\s+\"([^\"]+)\"", java.util.regex.Pattern.MULTILINE).matcher(text);
            if (include.find()) {
                // a file with includes keeps its name and directory, next to the files it includes
                String dir = "sources" + n++ + "/";
                include.reset();
                while (include.find()) {
                    Path included = source.resolveSibling(include.group(1));
                    myFixture.addFileToProject(dir + include.group(1), Files.readString(included, StandardCharsets.UTF_8));
                }
                path = dir + source.getFileName();
            }
            List<String> errors = problems(path, text, HighlightSeverity.ERROR);
            assertEmpty(source.toString(), errors);
        }
    }

    /** The builtins are the runtime's prelude, which must parse without errors. */
    public void testPreludeIsTheBuiltinsFile() {
        TscriptFile prelude = TscriptBuiltins.getFile(getProject());
        assertNotNull(prelude);
        assertFalse(PsiTreeUtil.hasErrorElements(prelude));
        assertTrue(prelude.getDeclarations().stream().anyMatch(d -> "print".equals(d.getName())));
        assertTrue(prelude.getDeclarations().stream().anyMatch(d -> "String".equals(d.getName())));
    }

    public void testNativeFunctionsDeclareTheirParameters() {
        assertProblem("native function f(a, b = 1); f(1, 2, 3);", "Too many arguments");
        assertProblem("native function f(a, b = 1); f();", "Missing argument for parameter 'a'");
        assertProblem("native function f;", "'(' expected");
        assertEmpty(problems("native function f(a, b = 1); f(1); f(b = 2, a = 1);", HighlightSeverity.WEAK_WARNING));
    }

    public void testBuiltinsAreCheckedLikeOtherFunctions() {
        assertProblem("print(1, 2);", "Too many arguments");
        assertProblem("\"abc\".find();", "Missing argument for parameter 'searchterm'");
    }

    public void testInternalTypesOfThePreludeAreNoBuiltins() {
        assertProblem("print(internal);", "internal");
    }

    public void testValidCodeHasNoProblems() {
        List<String> problems = problems("""

                class A {
                public:
                    var x;
                    constructor(x) { this.x = x; }
                    function get() { return x; }
                }
                class B : A {
                public:
                    constructor() : super(1) {}
                    overridden function get() { return super.get() + 1; }
                }
                print(B().get());
                """, HighlightSeverity.WEAK_WARNING);
        assertEmpty(problems);
    }

    public void testSuperClassImportedByUse() {
        String n = "namespace N { class C { public: function f() { return 1; } } }\n";
        assertEmpty(problems(n + "use N.C;\nclass D : C { public: function g() { return f(); } }\nprint(D().g());", HighlightSeverity.WARNING));
        assertEmpty(problems(n + "function h() { use N.C; class D : C {} return D().f(); }\nprint(h());", HighlightSeverity.WARNING));
        // only the directives before the class count (the compiler reports the error)
        List<String> problems = problems(n + "class D : C {}\nuse N.C;", HighlightSeverity.WEAK_WARNING);
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("Tscript compiler: can not find class 'C'")));
    }

    public void testSameEntityImportedOnDifferentPaths() {
        assertEmpty(problems("namespace A { namespace B { var x = 1; } }\nuse A.B;\nuse A.B.x;\nuse B.x;\nprint(x);", HighlightSeverity.WARNING));
        assertProblem("namespace A { var x = 1; }\nnamespace B { var x = 2; }\nuse A.x;\nuse B.x;\nprint(x);",
                "conflicts with another use directive");
    }

    public void testStatementsInNamespaces() {
        // also accepted by the compiler (its errors are reported, too)
        assertEmpty(problems("namespace N { var a = 1; for var i in 0:3 do a += i; print(a); function f() { return a; } }\nprint(N.f());",
                HighlightSeverity.WARNING));
        assertEmpty(problems("namespace N { var a = 0; while a < 3 do { a += 1; if a == 2 then break; } }\nprint(N.a);",
                HighlightSeverity.WARNING));
        assertProblem("namespace N { return 1; }", "'return' outside of a function");
        assertProblem("namespace N { break; }", "'break' outside of a loop");
    }

    private static final String TWO_INCLUDES = "include \"lib/a.tscript\";\ninclude \"lib/b.tscript\";\n";

    /** The errors (descriptions and highlighted texts) of the file with the two includes. */
    private List<String> includeErrors(String a, String b, String main) {
        myFixture.addFileToProject("lib/a.tscript", a);
        myFixture.addFileToProject("lib/b.tscript", b);
        myFixture.configureByText("main.tscript", TWO_INCLUDES + main);
        return myFixture.doHighlighting().stream()
                .filter(info -> info.getSeverity().compareTo(HighlightSeverity.ERROR) >= 0)
                .map(info -> info.getDescription() + " @ " + info.getText())
                .toList();
    }

    public void testNameCollisionOfIncludes() {
        List<String> errors = includeErrors("function f() { return 1; }\nvar x = 1;", "var x = 2;\nfunction f() { return 2; }", "print(f());");
        assertContainsElements(errors,
                "Name collision with include \"lib/b.tscript\": 'f', 'x' are declared in both @ include \"lib/a.tscript\";",
                "Name collision with include \"lib/a.tscript\": 'f', 'x' are declared in both @ include \"lib/b.tscript\";");
    }

    public void testCompilerErrorOfIncludedFileIsAtItsInclude() {
        // the compiler's error is at the include of the file it is in (not at the first include)
        List<String> errors = includeErrors("function f() { return 1; }", "function g() { return y; }", "print(f());");
        assertTrue(errors.toString(), errors.stream().anyMatch(e -> e.startsWith("Tscript compiler: can not find symbol 'y'")
                && e.endsWith("@ include \"lib/b.tscript\";")));
    }

    public void testNamespacesOfIncludesAreMerged() {
        assertEmpty(includeErrors("namespace N { function f() { return 1; } }", "namespace N { function g() { return 2; } }",
                "print(N.f() + N.g());"));
    }

    public void testNameCollisionOfNamespaceMembersOfIncludes() {
        List<String> errors = includeErrors("namespace N { function f() { return 1; } }", "namespace N { var f = 2; }", "print(N.f);");
        assertContainsElements(errors,
                "Name collision with include \"lib/b.tscript\": 'N.f' is declared in both @ include \"lib/a.tscript\";");
    }

    public void testNameCollisionOfNamespaceAndFunctionOfIncludes() {
        List<String> errors = includeErrors("namespace N { function f() {} }", "function N() {}", "print(1);");
        assertContainsElements(errors,
                "Name collision with include \"lib/a.tscript\": 'N' is declared in both @ include \"lib/b.tscript\";");
    }

    public void testFilesIncludedByBothIncludesDoNotCollide() {
        // as in the compiler, a file is included only once
        myFixture.addFileToProject("lib/c.tscript", "function f() { return 1; }");
        assertEmpty(includeErrors("include \"c.tscript\";\nfunction g() { return 2; }", "include \"c.tscript\";",
                "print(f() + g());"));
    }

    public void testNameCollisionOfIndirectlyIncludedFiles() {
        myFixture.addFileToProject("lib/c.tscript", "function f() { return 1; }");
        List<String> errors = includeErrors("include \"c.tscript\";", "function f() { return 2; }", "print(f());");
        assertContainsElements(errors,
                "Name collision with include \"lib/b.tscript\": 'f' is declared in both @ include \"lib/a.tscript\";",
                "Name collision with include \"lib/a.tscript\": 'f' is declared in both @ include \"lib/b.tscript\";");
    }

    public void testUnresolvedReference() {
        assertProblem("print(unknownName);", "Can not find symbol 'unknownName'");
    }

    public void testUnknownMemberIsAWarning() {
        myFixture.configureByText("test.tscript", "namespace java { native function loadClass; }\njava.toJavaString(1);");
        List<HighlightInfo> infos = myFixture.doHighlighting();
        HighlightInfo info = infos.stream().filter(i -> "Can not find member 'toJavaString'".equals(i.getDescription())).findFirst().orElse(null);
        assertNotNull(infos.toString(), info);
        assertEquals(HighlightSeverity.WARNING, info.getSeverity());
    }

    public void testUnresolvedModule() {
        assertProblem("import nowhere;", "Can not find module 'nowhere'");
    }

    public void testCompilerErrorsAreReported() {
        // the real compiler rejects this (it knows that 'y' is not defined)
        assertProblem("function f() { return y; }", "Tscript compiler:");
    }

    public void testSyntaxErrors() {
        assertProblem("var x = ;", "Expression expected");
        assertProblem("print(1)", "';' expected");
    }

    public void testSemanticChecks() {
        assertProblem("break;", "'break' outside of a loop");
        assertProblem("return 1;", "'return' outside of a function");
        assertProblem("const c = 1;\nc = 2;", "Can not assign a value to constant 'c'");
        assertProblem("var a = 1;\nvar a = 2;", "'a' is already defined in this scope");
        assertProblem("class A { public: abstract function f; }", "Abstract method in non-abstract class 'A'");
        assertProblem("abstract class A {}\nA();", "Abstract class 'A' can not be instantiated");
        assertProblem("function f(a, b) {}\nf(1, 2, 3);", "Too many arguments");
        assertProblem("function f(a, b) {}\nf(1);", "Missing argument for parameter 'b'");
        assertProblem("function f(a) {}\nf(c = 1);", "Unknown parameter 'c'");
        assertProblem("print(\"a\\qb\");", "Invalid escape sequence");
        assertProblem("class A { public: overridden function f() {} }", "has no super class");
    }

    public void testUnusedVariable() {
        assertProblem("function f() { var unused = 1; }", "Variable 'unused' is never used");
    }

    public void testInvalidFileNameAndQuickFix() {
        myFixture.configureByText("my-script.tscript", "print(1);");
        List<String> problems = myFixture.doHighlighting().stream().map(HighlightInfo::getDescription).filter(d -> d != null).toList();
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("'my-script' is no module name")));
        myFixture.launchAction(myFixture.findSingleIntention("Rename File"));
        assertEquals("my_script.tscript", myFixture.getFile().getName());
    }

    public void testModuleDeclarationIsAnErrorWithQuickFix() {
        myFixture.configureByText("main.tscript", "module main;\n\nprint(1);\n");
        List<String> problems = myFixture.doHighlighting().stream()
                .filter(info -> info.getSeverity() == com.intellij.lang.annotation.HighlightSeverity.ERROR)
                .map(HighlightInfo::getDescription).filter(d -> d != null).toList();
        assertEquals("one error (not also the compiler's): " + problems, 1, problems.size());
        assertTrue(problems.toString(), problems.get(0).startsWith("Module declarations were removed"));
        myFixture.launchAction(myFixture.findSingleIntention("Remove the module declaration"));
        myFixture.checkResult("print(1);\n");
    }

    /** Without a declaration the module is named after the file, which is fine for valid file names. */
    public void testNoMissingModuleWarningForValidFileNames() {
        myFixture.configureByText("my_script.tscript", "print(1);");
        List<String> problems = myFixture.doHighlighting().stream().map(HighlightInfo::getDescription).filter(d -> d != null).toList();
        assertFalse(problems.toString(), problems.stream().anyMatch(p -> p.contains("Missing module declaration")));
        assertEquals("my_script", ((com.tscript.intellij.psi.TscriptFile) myFixture.getFile()).getModuleName());
    }

    public void testStaticMethodDeclarationIsNotStyledLikeItsUsages() {
        myFixture.configureByText("statics.tscript", """

                class A {
                public:
                    static function make() { return 1; }
                }
                print(A.make());
                """);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        int declaration = text.indexOf("make");
        int usage = text.lastIndexOf("make");
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.STATIC_METHOD_DECLARATION, keyAt(infos, declaration));
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.STATIC_METHOD, keyAt(infos, usage));
    }

    public void testNamedArgumentsHaveTheirOwnCyanColor() {
        myFixture.configureByText("named.tscript", """

                function f(x, y = 2) { return x + y; }
                print(f(1, y = 3));
                """);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        var key = com.tscript.intellij.highlighting.TscriptColors.NAMED_ARGUMENT;
        int argument = text.lastIndexOf("y =");
        assertEquals(key, keyAt(infos, argument));
        HighlightInfo named = infos.stream().filter(i -> i.startOffset == argument && i.forcedTextAttributesKey == key).findFirst().orElseThrow();
        assertEquals("the '=' is colored too", "y =", text.substring(named.startOffset, named.endOffset));
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.PARAMETER, keyAt(infos, text.indexOf("x,")));

        var schemes = com.intellij.openapi.editor.colors.EditorColorsManager.getInstance();
        for (String name : List.of("Default", "Darcula")) {
            var attributes = schemes.getScheme(name).getAttributes(key);
            assertNotNull(name, attributes);
            java.awt.Color color = attributes.getForegroundColor();
            assertNotNull(name, color);
            assertTrue(name + " should be cyan: " + color, color.getGreen() > color.getRed() && color.getBlue() > color.getRed());
        }
    }

    public void testBuiltinFunctionsHaveThePyCharmBuiltinColor() {
        myFixture.configureByText("builtins.tscript", """

                print(String(1));
                """);
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        var key = com.tscript.intellij.highlighting.TscriptColors.BUILTIN_FUNCTION;
        assertEquals(key, keyAt(infos, text.indexOf("print")));
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.BUILTIN_TYPE, keyAt(infos, text.indexOf("String")));

        var schemes = com.intellij.openapi.editor.colors.EditorColorsManager.getInstance();
        assertEquals(new java.awt.Color(0x8888C6), schemes.getScheme("Darcula").getAttributes(key).getForegroundColor());
        assertEquals(new java.awt.Color(0x000080), schemes.getScheme("Default").getAttributes(key).getForegroundColor());
        var type = com.tscript.intellij.highlighting.TscriptColors.BUILTIN_TYPE;
        assertEquals(new java.awt.Color(0x8888C6), schemes.getScheme("Darcula").getAttributes(type).getForegroundColor());
        assertEquals(new java.awt.Color(0x000080), schemes.getScheme("Default").getAttributes(type).getForegroundColor());
    }

    public void testStaticMethodDeclarationsOfThePreludeAreNotItalic() throws IOException {
        String prelude = new String(Prelude.class.getClassLoader().getResourceAsStream(Prelude.RESOURCE).readAllBytes(), StandardCharsets.UTF_8);
        var file = myFixture.addFileToProject(Prelude.RESOURCE, prelude);
        myFixture.configureFromExistingVirtualFile(file.getVirtualFile());
        List<HighlightInfo> infos = myFixture.doHighlighting();
        String text = myFixture.getEditor().getDocument().getText();
        int join = text.indexOf("static native function join") + "static native function ".length();
        int find = text.indexOf("native function find") + "native function ".length();
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.STATIC_METHOD_DECLARATION, keyAt(infos, join));
        assertEquals(com.tscript.intellij.highlighting.TscriptColors.METHOD_DECLARATION, keyAt(infos, find));
    }

    private static com.intellij.openapi.editor.colors.TextAttributesKey keyAt(List<HighlightInfo> infos, int offset) {
        return infos.stream().filter(i -> i.startOffset == offset && i.forcedTextAttributesKey != null)
                .map(i -> i.forcedTextAttributesKey).findFirst().orElse(null);
    }
}
