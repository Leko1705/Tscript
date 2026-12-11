package runtime;

import com.tscript.compiler.tools.TscriptCompiler;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/** A file without a 'module' declaration is the module named like the file. */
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
    public void declaredModuleNameWins() throws Exception {
        Assertions.assertEquals("ok\nexit code: 0\n", TestProjects.run(Map.of(
                "main.tscript", "import text;\nprint(text.ok());\n",
                "whatever.tscript", "module text;\nfunction ok() { return \"ok\"; }\n")));
    }
}
