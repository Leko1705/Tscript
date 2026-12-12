package runtime;

import com.tscript.compiler.tools.TscriptCompiler;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * A file without a 'module' declaration is named after its path in the source directory
 * ({@code src/games/tetris.tscript} is {@code games.tetris}); a single file after its name.
 */
public class DefaultModuleNameTest {

    @Test
    public void defaultNames() {
        Assertions.assertEquals("main", TscriptCompiler.defaultModuleName("/project/src/main.tscript"));
        Assertions.assertEquals("my_lib", TscriptCompiler.defaultModuleName("my_lib.tscript"));
        Assertions.assertEquals("lib2", TscriptCompiler.defaultModuleName("lib2.tscript"), "identifiers may contain digits");
        Assertions.assertNull(TscriptCompiler.defaultModuleName("2lib.tscript"), "identifiers do not start with a digit");
        Assertions.assertNull(TscriptCompiler.defaultModuleName("my-lib.tscript"));
        Assertions.assertNull(TscriptCompiler.defaultModuleName("class.tscript"), "keywords are no names");
        Assertions.assertNull(TscriptCompiler.defaultModuleName(null));
    }

    @Test
    public void fileWithoutModuleDeclarationRuns() throws Exception {
        Assertions.assertEquals("hello\nexit code: 0\n", TestProjects.run(Map.of("main.tscript", "print(\"hello\");\n")));
    }

    @Test
    public void fileWithoutModuleDeclarationCanBeImported() throws Exception {
        Assertions.assertEquals("6\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import helpers;\nprint(helpers.triple(2));\n",
                "helpers.tscript", "function triple(x) { return 3 * x; }\n")));
    }

    @Test
    public void filesInFoldersAreNamedAfterTheirPath() throws Exception {
        Assertions.assertEquals("6\nround\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import games.helpers;\nimport shapes;\nprint(helpers.triple(2));\nprint(shapes.name());\n",
                "games/helpers.tscript", "function triple(x) { return 3 * x; }\n",
                "shapes/__init__.tscript", "function name() { return \"round\"; }\n")));
    }

    @Test
    public void packagesWithTheSameFileNamesDoNotCollide() throws Exception {
        Assertions.assertEquals("a\nb\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import a;\nimport b;\nprint(a.name());\nprint(b.name());\n",
                "a/__init__.tscript", "function name() { return \"a\"; }\n",
                "b/__init__.tscript", "function name() { return \"b\"; }\n")));
    }

    @Test
    public void matchingDeclarationIsAllowed() throws Exception {
        Assertions.assertEquals("6\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "module main;\nimport games.helpers;\nprint(helpers.triple(2));\n",
                "games/helpers.tscript", "module games.helpers;\nfunction triple(x) { return 3 * x; }\n")));
    }

    @Test
    public void mismatchingDeclarationWinsWithAWarning() throws Exception {
        String output = TestProjects.run(Map.of(
                "main.tscript", "import text;\nprint(text.ok());\n",
                "whatever.tscript", "module text;\nfunction ok() { return \"ok\"; }\n"));
        Assertions.assertTrue(output.startsWith("warning: the module is declared as 'text' but its location makes it module 'whatever'"), output);
        Assertions.assertTrue(output.endsWith("ok\nexit code: 0\n"), output);
    }

    @Test
    public void fileWhosePathNamesNoModuleIsNamedAfterTheFile() throws Exception {
        Assertions.assertEquals("6\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import helpers;\nprint(helpers.triple(2));\n",
                "my-folder/helpers.tscript", "function triple(x) { return 3 * x; }\n")));
    }
}
