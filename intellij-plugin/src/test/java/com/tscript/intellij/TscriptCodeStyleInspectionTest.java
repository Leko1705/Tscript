package com.tscript.intellij;

import com.intellij.application.options.CodeStyle;
import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.tscript.intellij.formatter.TscriptCodeStyleSettings;
import com.tscript.intellij.inspections.TscriptCodeStyleInspection;

import java.util.List;

public class TscriptCodeStyleInspectionTest extends BasePlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.enableInspections(new TscriptCodeStyleInspection());
    }

    /** The warnings of the inspection: description @ highlighted text. */
    private List<String> warnings(String text) {
        myFixture.configureByText("test.tscript", text);
        return infos().stream().map(info -> info.getDescription() + " @ " + info.getText()).toList();
    }

    private List<HighlightInfo> infos() {
        return myFixture.doHighlighting().stream()
                .filter(info -> info.getSeverity() == HighlightSeverity.WEAK_WARNING || info.getSeverity() == HighlightSeverity.WARNING)
                .filter(info -> info.getInspectionToolId() != null && info.getInspectionToolId().equals("TscriptCodeStyle"))
                .toList();
    }

    public void testWellFormattedCode() {
        assertEmpty(warnings("""
                class Point {
                    public:
                    var x: Integer | Null, y;
                    constructor(x = 0, y = 0) {
                        this.x = x;
                        this.y = y;
                    }
                }

                function sum(values, start = 0) {
                    var result = start;
                    for var v in values do result += v * 2 ^ 2;
                    return -result;
                }

                var p = Point(3, y = 4);
                var data = {"key": 0:10};
                if p.x > 0 and not (p.y == 1) then print(sum([1, 2], start = 1));
                """));
    }

    public void testNamedArgumentsAndDefaultValues() {
        assertEquals(List.of("Missing spaces around '=' in named argument @ ="),
                warnings("function foo(x) { return x; }\nprint(foo(x=3));\n"));
        assertEquals(List.of("Missing spaces around '=' of default value @ ="),
                warnings("function foo(x=1) { return x; }\n"));
        assertEquals(List.of("Missing space after '=' in closure @ ="),
                warnings("var f = function [n =1]() { return n; };\n"));
    }

    public void testOperators() {
        assertEquals(List.of("Missing spaces around '+' @ +"), warnings("var a = 1+2;\n"));
        assertEquals(List.of("Missing spaces around '=' @ ="), warnings("var a=1;\n"));
        assertEquals(List.of("Missing space before '==' @ =="), warnings("var a = 1== 2;\n"));
        assertEquals(List.of("Unexpected space after unary '-' @ -"), warnings("var b = - 1;\n"));
        assertEquals(List.of("Unexpected spaces around ':' in range @ :"), warnings("var r = 0 : 3;\n"));
        assertEquals(List.of("Unexpected space before ':' of type hint @ :"), warnings("var x : Integer = 1;\n"));
        assertEquals(List.of("Missing spaces around '|' @ |"), warnings("var x: Integer|Null = 1;\n"));
        assertEquals(List.of("Wrong spacing around ',' @ ,"), warnings("print(1 ,2);\n"));
        assertEquals(List.of("Missing space after 'if' @ if"), warnings("if(1 > 0) then print(1);\n"));
        assertEquals(List.of("Unexpected space after '(' @ ("), warnings("print( 1);\n"));
        assertEquals(List.of("Missing space before '{' @ {"), warnings("function f(){ }\n"));
    }

    public void testLines() {
        assertEquals(List.of("Wrong indentation: 4 spaces expected, 0 found @ print"),
                warnings("function f() {\nprint(1);\n}\n"));
        assertEquals(List.of("Trailing whitespace @    "), warnings("print(1);   \nprint(2);\n"));
        assertEquals(List.of("Too many blank lines @ print"), warnings("print(1);\n\n\n\n\nprint(2);\n"));
    }

    public void testSettingForNamedArguments() {
        TscriptCodeStyleSettings settings = CodeStyle.getSettings(getProject()).getCustomSettings(TscriptCodeStyleSettings.class);
        settings.SPACE_AROUND_EQ_IN_NAMED_ARGUMENTS = false;
        try {
            // Python style: no spaces around '=' of named arguments, but around assignments
            assertEmpty(warnings("function foo(x=1) { return x; }\nvar a = foo(x=3);\n"));
            assertEquals(List.of("Unexpected spaces around '=' in named argument @ ="),
                    warnings("function foo(x) { return x; }\nvar a = foo(x = 3);\n"));
        }
        finally {
            settings.SPACE_AROUND_EQ_IN_NAMED_ARGUMENTS = true;
        }
    }

    public void testReformatFileFix() {
        myFixture.configureByText("test.tscript", "function foo(x) {\nreturn x+1;\n}\nprint(foo(x=3));\n");
        myFixture.doHighlighting();
        IntentionAction fix = myFixture.getAllQuickFixes().stream()
                .filter(action -> action.getText().equals("Reformat file")).findFirst().orElseThrow();
        myFixture.launchAction(fix);
        myFixture.checkResult("function foo(x) {\n    return x + 1;\n}\nprint(foo(x = 3));\n");
        assertEmpty(infos());
    }

    public void testReformatLineFix() {
        myFixture.configureByText("test.tscript", "var a=1;\nprint(foo(x=<caret>3));\n");
        myFixture.launchAction(myFixture.findSingleIntention("Reformat this line"));
        myFixture.checkResult("var a=1;\nprint(foo(x = 3));\n");
    }

    public void testNames() {
        assertEquals(List.of(
                        "Class name 'point' should start with a capital letter @ point",
                        "Function name 'Draw' should start with a lower case letter or '_' @ Draw",
                        "Namespace name 'Stuff' should start with a lower case letter or '_' @ Stuff",
                        "Variable name 'Count' should start with a lower case letter or '_' @ Count"),
                warnings("class point {}\nfunction Draw() {}\nnamespace Stuff {}\nvar Count = 1;\n").stream().sorted().toList());
        // parameters are not checked (as by the compiler)
        assertEmpty(warnings("function f(X) { return X; }\n"));
    }

    public void testRenameFix() {
        myFixture.configureByText("test.tscript", "class po<caret>int {}\nvar p = point();\n");
        myFixture.launchAction(myFixture.findSingleIntention("Rename 'point' to 'Point'"));
        myFixture.checkResult("class Point {}\nvar p = Point();\n");
    }

    public void testCheckstyleProjectsGetWarnings() {
        myFixture.addFileToProject("tscript.toml", "[build]\ncheckstyle = true\n[run]\nmain = \"main\"\n");
        myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("src/main.tscript",
                "class point {}\nfunction f() {\nprint(1);\n}\nprint(1+2);\n").getVirtualFile());
        List<String> found = infos().stream().map(info -> info.getSeverity().getName() + " " + info.getDescription()).sorted().toList();
        assertEquals(List.of(
                "WARNING Class name 'point' should start with a capital letter",
                "WARNING Wrong indentation: 4 spaces expected, 0 found",
                "WEAK WARNING Missing spaces around '+'"), found);
    }
}
