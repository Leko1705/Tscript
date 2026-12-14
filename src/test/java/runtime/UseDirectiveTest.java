package runtime;

import com.tscript.compiler.tools.TscriptBytecodeInspector;
import com.tscript.compiler.tools.TscriptCompiler;
import com.tscript.runtime.stroage.Module;
import com.tscript.runtime.stroage.loading.ModuleLoaderImpl;
import com.tscript.runtime.typing.Member;
import com.tscript.runtime.typing.Visibility;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Use directives are resolved by the compiler: a name imported by {@code use a.b.c;} is an alias of
 * the path {@code a.b.c} in the scope of the directive (see TODO.md / docs).
 */
public class UseDirectiveTest {

    private static String run(String code) throws IOException {
        return TestProjects.run(Map.of("main.tscript", code));
    }

    private static void assertOutput(String code, String expected) throws IOException {
        Assertions.assertEquals(expected + "\nexit code: 0\n", run(code), code);
    }

    private static void assertCompileError(String code, String message) throws IOException {
        String output = run(code);
        Assertions.assertTrue(output.contains("compile error") && output.contains(message),
                "expected compile error '" + message + "' for:\n" + code + "\nbut got:\n" + output);
    }

    private static void assertRuntimeError(String code, String message) throws IOException {
        String output = run(code);
        Assertions.assertTrue(!output.contains("compile error") && output.contains(message)
                        && output.contains("exit code: 1"),
                "expected runtime error '" + message + "' for:\n" + code + "\nbut got:\n" + output);
    }

    private static final String AB = "namespace A { var x = 1; function q() { return 1; } } "
            + "namespace B { var x = 2; function y() { return 2; } } ";

    @Test
    public void variants() throws IOException {
        assertOutput("""
                namespace a { namespace b { var y = "hello"; function f() { return "f"; } } }
                { use namespace a; print(b.y); }
                { use namespace a.b; print(y); }
                { use a.b.y; print(y); }
                { from a use namespace b; print(y); }
                { from a use b.y; print(y); }
                { from a.b use y; print(y); }
                { from a.b use y as z, f; print(z + f()); }
                """, "hello\nhello\nhello\nhello\nhello\nhello\nhellof");
    }

    @Test
    public void namesOfFunctionsAreVisibleInNestedFunctionsAndLambdas() throws IOException {
        assertOutput("function f() { use namespace math; var g = function() { return cos(0); }; return g(); } print(f());", "1");
        assertOutput("function f() { use namespace math; function g() { return cos(0); } return g(); } print(f());", "1");
    }

    @Test
    public void namesBelongToTheirBlock() throws IOException {
        assertOutput(AB + "function f() { { use A.x; print(x); } { use B.x; print(x); } } f();", "1\n2");
        assertCompileError(AB + "function f() { use namespace A; { use B.y; } return y(); } print(f());",
                "can not find symbol 'y'");
        assertOutput(AB + "for var i in 0:2 do { use A.x; print(x); }", "1\n1");
    }

    @Test
    public void namesThatCanNotBeFoundAreCompileErrors() throws IOException {
        assertCompileError("use namespace math; function f() { return coss(0); } print(1);", "can not find symbol 'coss'");
        assertCompileError(AB + "use A.nothing;", "nothing");
        assertCompileError("use nowhere.x;", "can not find symbol 'nowhere'");
    }

    @Test
    public void namesInFunctionsAreAvailableAfterTheDirective() throws IOException {
        assertCompileError(AB + "function f() { var r = q(); use A.q; return r; }", "used before the use directive");
    }

    @Test
    public void namesOnTheTopLevelAreAvailableInTheWholeModuleOnceExecuted() throws IOException {
        assertOutput("""
                function f(x) { return cos(x) + max(1, 2); }
                use namespace math;
                print(f(0));
                """, "3");
        assertRuntimeError("function f() { return cos(0); } print(f()); use namespace math;", "can not find 'cos'");
        assertRuntimeError("print(cos(0)); use namespace math;", "can not find 'cos'");
        // in a namespace
        assertOutput("namespace N { use namespace math; function f() { return cos(0); } } print(N.f());", "1");
    }

    @Test
    public void conflicts() throws IOException {
        assertCompileError(AB + "function f() { use A.x; var x = 2; }", "conflicts with a declaration");
        assertCompileError(AB + "function f() { var x = 2; use A.x; }", "conflicts with a declaration");
        assertCompileError(AB + "var x = 3; use namespace A;", "conflicts with a declaration");
        assertCompileError(AB + "use namespace A; use namespace B;", "conflicts with another use directive");
        assertCompileError("namespace N { function print(x) { } } use namespace N; print(5);", "conflicts with the builtin 'print'");
        // inside a function, an imported name hides the builtin
        assertOutput("namespace N { function print(x) { } } function f() { use namespace N; print(5); } f(); print(6);", "6");
        // the same entity twice is tolerated
        assertOutput(AB + "use A.x; use A.x; use namespace A; print(x);", "1");
        // use x; reserves the name x
        assertCompileError("function g() { return 1; } function f() { use g; var g = 2; return g; }", "conflicts with a declaration");
        assertOutput("function g() { return 1; } function f() { var g = 2; use g; return g; } print(f()); var x = 1; use x; print(x);", "2\n1");
    }

    @Test
    public void theSameEntityOnDifferentPathsIsTolerated() throws IOException {
        String ab = "namespace A { namespace B { var x = 1; } } ";
        assertOutput(ab + "use A.B; use A.B.x; use B.x; print(x);", "1");
        assertOutput(ab + "use A.B as C; use C.x; from A.B use x; print(x);", "1");
        assertOutput(ab + "function f() { use A.B; use namespace B; use A.B.x; return x; } print(f());", "1");
        assertOutput("function f() { use math as m; use m.sqrt; use math.sqrt; return sqrt(4); } print(f());", "2");
        assertOutput("class C { public: static var s = 1; } use C as K; use K.s; use C.s; print(s);", "1");
        // different entities still conflict
        assertCompileError(ab + "namespace D { var x = 2; } use A.B.x; use D.x;", "conflicts with another use directive");
        assertCompileError("var o = 1; var p = 1; use o as y; use p as y;", "conflicts with another use directive");
    }

    @Test
    public void superClassesCanBeImportedByUseDirectives() throws IOException {
        String n = "namespace N { class C { public: function f() { return 1; } } } ";
        assertOutput(n + "use N.C; class D : C {} print(D().f());", "1");
        assertOutput(n + "use N.C as Base; class D : Base { public: constructor() : super() {} } print(D().f());", "1");
        assertOutput(n + "use namespace N; class D : C {} print(D().f());", "1");
        assertOutput(n + "use N; class D : N.C {} print(D().f());", "1");
        assertOutput("namespace N { namespace M { class C { public: function f() { return 3; } } } } "
                + "use N.M; class D : M.C {} print(D().f());", "3");
        assertOutput(n + "namespace S { use N.C; class D : C {} } print(S.D().f());", "1");
        assertOutput(n + "function g() { use N.C; class D : C {} return D().f(); } print(g());", "1");
        assertOutput(n + "\nfunction h() { use N.C; class D : C {} return D().f(); }\nprint(h());", "1");
        // the imported name hides a class of an enclosing scope
        assertOutput("class C { public: function f() { return 0; } } " + n
                + "function g() { use N.C; class D : C {} return D().f(); } print(g()); class E : C {} print(E().f());", "1\n0");
        // a member of the super class is inherited
        assertOutput(n + "use N.C; class D : C { public: function g() { return f() + 1; } } print(D().g());", "2");
        // as in the reference implementation, only directives before the class count
        assertCompileError(n + "class D : C {} use N.C;", "can not find class 'C'");
        assertCompileError("namespace N { var v = 1; } use N.v; class D : v {}", "can not find class 'v'");
        assertCompileError("namespace N { namespace M { var v = 1; } } use N.M; class D : M.v {}", "can not find class 'M.v'");
    }

    @Test
    public void superClassesOfImportedModulesCanBeImportedByUseDirectives() throws IOException {
        String lib = "class Base { public: function f() { return 5; } } namespace N { class C { public: function f() { return 6; } } }";
        Assertions.assertEquals("5\n6\n6\nexit code: 0\n", TestProjects.run(Map.of(
                "lib.tscript", lib,
                "main.tscript", "import lib; use lib.Base; class D : Base {} print(D().f()); "
                        + "use lib.N; class E : N.C {} print(E().f()); "
                        + "from lib use N.C as K; class F : K {} print(F().f());")));
    }

    @Test
    public void importedNamesAreAliases() throws IOException {
        assertOutput("var n = 5; use n as m; n = 6; print(m); m = 7; print(n);", "6\n7");
        assertOutput("namespace N { var v = 1; } use N.v; v = 3; print(N.v); N.v += 1; print(v); v += 2; print(N.v);", "3\n4\n6");
        assertOutput("""
                class P { public: var x; constructor(x) { this.x = x; } }
                var o = P(1);
                use o.x as y;
                o = P(2);
                print(y);
                y = 5;
                print(o.x);
                """, "2\n5");
        assertOutput("class C { public: static var s = 4; static function q() { return 2; } } use C.s, C.q; print(s + q());", "6");
    }

    @Test
    public void localsCanNotBeUsedInNestedFunctions() throws IOException {
        assertCompileError("function f() { var n = 1; use n as m; var g = function() { return m; }; return g(); }",
                "can not access");
        assertOutput("function f() { var n = 1; use n as m; n = 2; return m; } print(f());", "2");
    }

    @Test
    public void useNamespaceNeedsANamespace() throws IOException {
        assertCompileError("class C { private: static function p() { return 1; } public: static function q() { return 2; } } use namespace C;",
                "'C' is not a namespace");
        assertCompileError("namespace A { function a() { return 1; } } use namespace A.a;", "'A.a' is not a namespace");
        assertCompileError("var d = {\"k\": 1}; use namespace d;", "'d' is not a namespace");
        assertCompileError("namespace N { function f() { return 1; } } use N.g;", "g");
    }

    @Test
    public void namesOfImportedModules() throws IOException {
        Map<String, String> sources = Map.of(
                "lib.tscript", "function f() { return 3; } namespace N { function g() { return 4; } }",
                "main.tscript", "import lib; use lib.f; use lib.N.g as gg; function h() { return f() + gg(); } print(f()); print(gg()); print(h());");
        Assertions.assertEquals("3\n4\n7\nexit code: 0\n", TestProjects.run(sources));

        String output = TestProjects.run(Map.of(
                "lib.tscript", "namespace N { function g() { return 4; } }",
                "main.tscript", "import lib; use namespace lib.N; print(g());"));
        Assertions.assertTrue(output.contains("compile error") && output.contains("not known at compile time"), output);
    }

    @Test
    public void builtinsCanNotBeAssignedThroughAliases() throws IOException {
        assertCompileError("function f() { use print; print = 3; }", "print");
    }

    private static String bytecode(String code) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new TscriptBytecodeInspector().run(
                new ByteArrayInputStream(code.getBytes(StandardCharsets.UTF_8)), out, new String[0]);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static int count(String text, String part) {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    @Test
    public void onlyCheckedDirectivesHaveFlags() {
        // no code may run before the directive: no flag, nothing set
        String code = bytecode(AB + "use A.q; from B use y; print(q() + y());");
        Assertions.assertEquals(0, count(code, "use#"), code);
        Assertions.assertEquals(0, count(code, "CHECK_USED"), code);

        // only the directive that is checked gets a flag
        code = bytecode(AB + "function f() { return q(); } use A.q; from B use y; print(f() + y());");
        Assertions.assertEquals(1, count(code, "var use#"), code);
        Assertions.assertEquals(1, count(code, "CHECK_USED"), code);
        Assertions.assertEquals(1, count(code, "PUSH_BOOL true"), code);
    }

    @Test
    public void namesOfOneDirectiveShareTheFlag() throws IOException {
        String program = AB + "function f() { return q() + y(); } use A.q, B.y; print(f());";
        String code = bytecode(program);
        Assertions.assertEquals(1, count(code, "var use#"), code);
        Assertions.assertEquals(2, count(code, "CHECK_USED"), code);
        Assertions.assertEquals(1, count(code, "PUSH_BOOL true"), code);
        assertOutput(program, "3");

        program = AB + "function f() { return x + y(); } from B use x, y; print(f());";
        code = bytecode(program);
        Assertions.assertEquals(1, count(code, "var use#"), code);
        assertOutput(program, "4");

        // the second name of the directive is checked with the shared flag
        assertRuntimeError(AB + "function f() { return y(); } print(f()); use A.q, B.y;", "can not find 'y'");
        assertRuntimeError("namespace N { function g() { return 5; } } "
                + "namespace M { function h() { return gg(); } var r = h(); use N.g, N.g as gg; }", "can not find 'gg'");

        // all names of a directive in a namespace belong to the namespace
        assertOutput("namespace N { function g() { return 5; } } "
                + "namespace M { function h() { return g() + gg(); } use N.g, N.g as gg; } print(M.h());", "10");
    }

    @Test
    public void flagsArePrivateGlobals() throws Exception {
        String program = AB + "var v = 1; function f() { return q(); } use A.q; print(f());";
        String code = bytecode(program);
        Assertions.assertTrue(code.contains("\tvar use#0 PRIVATE"), code);
        Assertions.assertTrue(code.contains("\tvar v PUBLIC"), code);
        Assertions.assertTrue(code.contains("\tconst A PUBLIC"), code);

        ByteArrayOutputStream bytecode = new ByteArrayOutputStream();
        new TscriptCompiler().run(new ByteArrayInputStream(program.getBytes(StandardCharsets.UTF_8)), bytecode, null);
        File file = File.createTempFile("use-flags", ".tscriptc");
        try {
            Files.write(file.toPath(), bytecode.toByteArray());
            Module module = new ModuleLoaderImpl(null).loadModule(file);
            Member flag = module.loadMember("use#0");
            Assertions.assertEquals(Visibility.PRIVATE, flag.getVisibility());
            Assertions.assertTrue(flag.isMutable());
            Member v = module.loadMember("v");
            Assertions.assertEquals(Visibility.PUBLIC, v.getVisibility());
            Assertions.assertTrue(v.isMutable());
            Member a = module.loadMember("A");
            Assertions.assertEquals(Visibility.PUBLIC, a.getVisibility());
            Assertions.assertFalse(a.isMutable());
        }
        finally {
            Files.deleteIfExists(file.toPath());
        }
    }
}
