package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Modules that import each other. A module that is imported while it is still being loaded (a
 * cycle) hands out what it has defined so far: its functions and the classes that do not depend
 * on an import are defined before its imports run.
 */
public class CyclicImportTest {

    private static String run(String... files) throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        for (int i = 0; i < files.length; i += 2) sources.put(files[i], files[i + 1]);
        return TestProjects.run(sources);
    }

    @Test
    public void classesOfModulesThatImportEachOther() throws Exception {
        Assertions.assertEquals("true\ntrue\nb of a\nexit code: 0\n", run(
                "a.tscript", """
                        from b import B;
                        class A { public: function make() { return B(); } function name() { return "a"; } }
                        """,
                "b.tscript", """
                        from a import A;
                        class B {
                            public:
                            function isA(x) { return Type(x) == A; }
                            function describe() { return "b of " + A().name(); }
                        }
                        """,
                "main.tscript", """
                        from a import A;
                        from b import B;
                        print(B().isA(A()));
                        print(Type(A().make()) == B);
                        print(B().describe());
                        """));
    }

    @Test
    public void functionsOfModulesThatImportEachOther() throws Exception {
        Assertions.assertEquals("even\nodd\nexit code: 0\n", run(
                "even.tscript", """
                        from odd import isOdd;
                        function isEven(n) { if n == 0 then return true; return isOdd(n - 1); }
                        """,
                "odd.tscript", """
                        from even import isEven;
                        function isOdd(n) { if n == 0 then return false; return isEven(n - 1); }
                        """,
                "main.tscript", """
                        from even import isEven;
                        from odd import isOdd;
                        if isEven(4) then print("even");
                        if isOdd(3) then print("odd");
                        """));
    }

    @Test
    public void subclassOfAClassOfAModuleInTheCycle() throws Exception {
        // Shape is defined before the imports of shapes run, so scene can extend it
        Assertions.assertEquals("circle\nexit code: 0\n", run(
                "shapes.tscript", """
                        from scene import Scene;
                        class Shape { public: function name() { return "shape"; } }
                        function newScene() { return Scene(); }
                        """,
                "scene.tscript", """
                        from shapes import Shape;
                        class Circle : Shape { public: function name() { return "circle"; } }
                        class Scene { public: function first() { return Circle(); } }
                        """,
                "main.tscript", """
                        from shapes import newScene;
                        print(newScene().first().name());
                        """));
    }

    @Test
    public void staticInitializersThatUseAnImportRunAfterTheImports() throws Exception {
        Assertions.assertEquals("3\nexit code: 0\n", run(
                "config.tscript", """
                        function size() { return 3; }
                        """,
                "board.tscript", """
                        from config import size;
                        class Board { public: static var cells = size(); }
                        """,
                "main.tscript", """
                        from board import Board;
                        print(Board.cells);
                        """));
    }

    @Test
    public void staticInitializersThatCallCodeOfTheModuleRunAfterTheImports() throws Exception {
        // the function and the constructor use an import when they are called
        Assertions.assertEquals("3\n3\nexit code: 0\n", run(
                "config.tscript", """
                        function size() { return 3; }
                        """,
                "board.tscript", """
                        from config import size;
                        function countCells() { return size(); }
                        class Cell { public: var n; constructor() { n = size(); } }
                        class Board { public: static var cells = countCells(); static var cell = Cell(); }
                        """,
                "main.tscript", """
                        from board import Board;
                        print(Board.cells);
                        print(Board.cell.n);
                        """));
    }

    @Test
    public void aClassWithAnImportedSuperClassIsDefinedAfterTheImports() throws Exception {
        String output = run(
                "base.tscript", """
                        class Base {}
                        """,
                "a.tscript", """
                        from base import Base;
                        from b import B;
                        class A : Base {}
                        """,
                "b.tscript", """
                        from a import A;
                        class B {}
                        """,
                "main.tscript", """
                        from a import A;
                        print(A);
                        """);
        Assertions.assertTrue(output.contains("a.A is not defined yet: the module a is still loading (it imports this module)"), output);
    }

    @Test
    public void aNameThatIsNotDefinedYetIsAnError() throws Exception {
        // a variable is assigned when the statements of its module run, after the imports
        String output = run(
                "a.tscript", """
                        from b import f;
                        var x = 1;
                        """,
                "b.tscript", """
                        from a import x;
                        function f() { return x; }
                        """,
                "main.tscript", """
                        from a import x;
                        print(x);
                        """);
        Assertions.assertTrue(output.contains("a.x is not defined yet: the module a is still loading (it imports this module)"), output);
    }
}
