package runtime.jit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Loops that use names imported by use directives (aliases of their paths, checked by CHECK_USED
 * where the directive is on the top level) are traced and compiled, are not invalidated by the
 * checks, and give the same results as the interpreter.
 */
public class UseTraceTest {

    private static final String[] KEYS = {
            "tscript.jit.threshold", "tscript.jit.threshold2", "tscript.jit.threshold3", "tscript.jit.debug"};

    @Test
    public void loopsUsingImportedNamesAreCompiled() throws Exception {
        String output = run(Map.of("main.tscript", program()), true, true);
        Assertions.assertFalse(output.contains("unsupported instruction"), "a trace was aborted:\n" + output);
        Assertions.assertTrue(output.contains("[jit] compiled loop hyp") || output.contains("[jit] compiled function hyp")
                || output.contains("compiled loop __main__"), "the loop calling hyp was not compiled:\n" + output);
        Assertions.assertTrue(output.contains("[jit] compiled loop local"), "the loop of local was not compiled:\n" + output);
        Assertions.assertFalse(output.contains("invalidated image"), "compiled code was invalidated:\n" + output);
    }

    @Test
    public void importedNamesGiveTheSameResultsAsTheInterpreter() throws Exception {
        Map<String, String> sources = Map.of("main.tscript", program());
        String interpreted = run(sources, false, false);
        Assertions.assertTrue(interpreted.contains("has no member 'v'"), interpreted);
        Assertions.assertEquals(interpreted, run(sources, true, false));
    }

    private static String program() throws Exception {
        return Files.readString(Path.of("src/test/resources/jit/use.tscript"));
    }

    private static String run(Map<String, String> sources, boolean jit, boolean debug) throws Exception {
        if (jit) for (int i = 0; i < 3; i++) System.setProperty(KEYS[i], "2");
        if (debug) System.setProperty("tscript.jit.debug", "true");
        try {
            return runtime.TestProjectsAccess.run(sources, "jit = " + jit);
        }
        finally {
            for (String key : KEYS) System.clearProperty(key);
        }
    }
}
