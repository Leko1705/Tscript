package runtime.jit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Loops that use 'this' as a value (PUSH_OBJECT) are traced and compiled instead of aborting,
 * and the compiled code yields the complete object, also in the code of a super class.
 */
public class PushObjectTraceTest {

    private static final String[] KEYS = {
            "tscript.jit.threshold", "tscript.jit.threshold2", "tscript.jit.threshold3", "tscript.jit.debug"};

    @Test
    public void loopsUsingThisAsValueAreCompiled() throws Exception {
        String output = run(true);
        Assertions.assertFalse(output.contains("unsupported instruction PUSH_OBJECT"),
                "a trace was aborted at PUSH_OBJECT:\n" + output);
        Assertions.assertTrue(output.contains("[jit] compiled"), "nothing was compiled:\n" + output);
    }

    @Test
    public void compiledCodeYieldsTheCompleteObject() throws Exception {
        Assertions.assertEquals(String.join("\n",
                "5550", "600", "100", "true", "true", "<Type Derived>", "30", "true", "2", "11300", "exit code: 0", ""),
                run(false));
    }

    private static String run(boolean debug) throws Exception {
        String program = Files.readString(Path.of("src/test/resources/jit/push_object.tscript"));
        for (int i = 0; i < 3; i++) System.setProperty(KEYS[i], "2");
        if (debug) System.setProperty("tscript.jit.debug", "true");
        try {
            return runtime.TestProjectsAccess.run(Map.of("main.tscript", program), "jit = true");
        }
        finally {
            for (String key : KEYS) System.clearProperty(key);
        }
    }
}
