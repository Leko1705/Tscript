package runtime;

import com.tscript.compiler.impl.parse.TscriptParser;
import com.tscript.compiler.impl.utils.TCTree;
import com.tscript.compiler.source.utils.CompileException;
import com.tscript.compiler.tools.ToolFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Operator functions and type hints (checked by the compiler, no effect at runtime). */
public class OperatorAndTypeHintTest {

    @Test
    public void operatorFunctions() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                class A {
                public:
                    var v;
                    constructor(v) { this.v = v; }
                    operator function __str__() { return "A(" + v + ")"; }
                }
                class B : A {
                public:
                    constructor() : super(2) {}
                    overridden operator function __str__() { return "B"; }
                }
                class C {
                public:
                    function __str__() { return "C"; }   # without the keyword: still an operator function
                }
                enum E { X }
                print(A(1));
                print([A(1), B()]);
                print(A(3).__str__());
                print(C());
                print(E.X);
                """));
        Assertions.assertEquals("A(1)\n[A(1),B]\nA(3)\nC\nX\nexit code: 0\n", output);
    }

    @Test
    public void invalidOperatorFunctions() {
        Assertions.assertEquals("'__add__' is no operator function (operator functions: __str__)",
                compileError("class A { public: operator function __add__(o) {} }"));
        Assertions.assertEquals("operator function '__str__' must have no parameters",
                compileError("class A { public: operator function __str__(x) {} }"));
        Assertions.assertEquals("operator functions can not be static",
                compileError("class A { public: static operator function __str__() {} }"));
        Assertions.assertEquals("operator functions are only allowed in classes",
                compileError("operator function __str__() {}"));
        Assertions.assertEquals("'operator' is only allowed for functions",
                compileError("class A { public: operator var x; }"));
    }

    @Test
    public void typeHints() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                class A {
                public:
                    var v: Integer | Null;
                    constructor(v: Integer = 3) { this.v = v; }
                    function get(): Integer { return v; }
                }
                function f(x: Integer | Real, y: threading.Thread | Any = null, z: null | String = "z"): String {
                    return "f" + x + z;
                }
                var g: Function = function[a: Integer = 1](x: Integer): Integer { return a + x; };
                print(f(1));
                print(g(2));
                print(A().get());
                print(f("no runtime checks"));
                """));
        Assertions.assertEquals("f1z\n3\n3\nfno runtime checksz\nexit code: 0\n", output);
    }

    @Test
    public void uninitializedVariablesInLists() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                var a, b = 2, c: Integer;
                class Shape { }
                class Rectangle : Shape {
                private:
                    var w, h;
                public:
                    constructor(w, h) { this.w = w; this.h = h; }
                    function area() { return w * h; }
                }
                function f() { var x, y = 4; return [x, y]; }
                print([a, b, c]);
                print(Rectangle(2, 3).area());
                print(f());
                """));
        Assertions.assertEquals("[null,2,null]\n6\n[null,4]\nexit code: 0\n", output);
    }

    @Test
    public void typeHintsAreKeptInTheTree() {
        TCTree.TCRootTree root = TscriptParser.getDefaultSetup(new ByteArrayInputStream(
                "function f(x: Integer | Any, y: a.B | Null): Real | Integer {}".getBytes(StandardCharsets.UTF_8))).parseProgram();
        TCTree.TCFunctionTree f = (TCTree.TCFunctionTree) root.definitions.get(0);
        Assertions.assertEquals("Any", f.parameters.get(0).typeHint.toString());
        Assertions.assertTrue(f.parameters.get(0).typeHint.isAny());
        Assertions.assertEquals("a.B | Null", f.parameters.get(1).typeHint.toString());
        Assertions.assertEquals("Real | Integer", f.returnHint.toString());
    }

    @Test
    public void invalidTypeHints() {
        Assertions.assertEquals("type name expected", compileError("function f(x: 3) {}"));
        Assertions.assertEquals("type name expected", compileError("function f(x: Integer |) {}"));
        Assertions.assertNull(compileError("native function n(x: String): Boolean;"));
    }

    private static String compileError(String program) {
        try {
            ToolFactory.createDefaultTscriptCompiler().run(
                    new ByteArrayInputStream(program.getBytes(StandardCharsets.UTF_8)), new ByteArrayOutputStream(), null);
            return null;
        }
        catch (CompileException e) {
            return e.message;
        }
    }
}
