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
    public void testRepositorySourcesHaveNoErrors() throws IOException {
        int n = 0;
        for (Path source : TscriptTestUtil.repositorySources()) {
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
        assertProblem("module m; native function f(a, b = 1); f(1, 2, 3);", "Too many arguments");
        assertProblem("module m; native function f(a, b = 1); f();", "Missing argument for parameter 'a'");
        assertProblem("module m; native function f;", "'(' expected");
        assertEmpty(problems("module m; native function f(a, b = 1); f(1); f(b = 2, a = 1);", HighlightSeverity.WEAK_WARNING));
    }

    public void testBuiltinsAreCheckedLikeOtherFunctions() {
        assertProblem("module m; print(1, 2);", "Too many arguments");
        assertProblem("module m; \"abc\".find();", "Missing argument for parameter 'searchterm'");
    }

    public void testInternalTypesOfThePreludeAreNoBuiltins() {
        assertProblem("module m; print(internal);", "internal");
    }

    public void testValidCodeHasNoProblems() {
        List<String> problems = problems("""
                module demo;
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

    public void testUnresolvedReference() {
        assertProblem("module m;\nprint(unknownName);", "Can not find symbol 'unknownName'");
    }

    public void testUnknownMemberIsAWarning() {
        myFixture.configureByText("test.tscript", "module m;\nnamespace java { native function loadClass; }\njava.toJavaString(1);");
        List<HighlightInfo> infos = myFixture.doHighlighting();
        HighlightInfo info = infos.stream().filter(i -> "Can not find member 'toJavaString'".equals(i.getDescription())).findFirst().orElse(null);
        assertNotNull(infos.toString(), info);
        assertEquals(HighlightSeverity.WARNING, info.getSeverity());
    }

    public void testUnresolvedModule() {
        assertProblem("module m;\nimport nowhere;", "Can not find module 'nowhere'");
    }

    public void testCompilerErrorsAreReported() {
        // the real compiler rejects this (it knows that 'y' is not defined)
        assertProblem("module m;\nfunction f() { return y; }", "Tscript compiler:");
    }

    public void testSyntaxErrors() {
        assertProblem("module m;\nvar x = ;", "Expression expected");
        assertProblem("module m;\nprint(1)", "';' expected");
    }

    public void testSemanticChecks() {
        assertProblem("module m;\nbreak;", "'break' outside of a loop");
        assertProblem("module m;\nreturn 1;", "'return' outside of a function");
        assertProblem("module m;\nconst c = 1;\nc = 2;", "Can not assign a value to constant 'c'");
        assertProblem("module m;\nvar a = 1;\nvar a = 2;", "'a' is already defined in this scope");
        assertProblem("module m;\nclass A { public: abstract function f; }", "Abstract method in non-abstract class 'A'");
        assertProblem("module m;\nabstract class A {}\nA();", "Abstract class 'A' can not be instantiated");
        assertProblem("module m;\nfunction f(a, b) {}\nf(1, 2, 3);", "Too many arguments");
        assertProblem("module m;\nfunction f(a, b) {}\nf(1);", "Missing argument for parameter 'b'");
        assertProblem("module m;\nfunction f(a) {}\nf(c = 1);", "Unknown parameter 'c'");
        assertProblem("module m;\nprint(\"a\\qb\");", "Invalid escape sequence");
        assertProblem("module m;\nclass A { public: overridden function f() {} }", "has no super class");
    }

    public void testUnusedVariable() {
        assertProblem("module m;\nfunction f() { var unused = 1; }", "Variable 'unused' is never used");
    }

    public void testMissingModuleAndQuickFix() {
        myFixture.configureByText("my-script.tscript", "print(1);");
        List<String> problems = myFixture.doHighlighting().stream().map(HighlightInfo::getDescription).filter(d -> d != null).toList();
        assertTrue(problems.toString(), problems.stream().anyMatch(p -> p.contains("Missing module declaration")));
        myFixture.launchAction(myFixture.findSingleIntention("Add 'module my_script;'"));
        assertTrue(myFixture.getEditor().getDocument().getText().startsWith("module my_script;"));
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
                module statics;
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
                module named;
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
                module builtins;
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
