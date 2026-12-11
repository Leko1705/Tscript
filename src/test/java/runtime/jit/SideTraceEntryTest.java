package runtime.jit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * An entry guard of a side trace (a speculation on the type of an entry value) must restore
 * the local variables of the frame, not only its operand stack.
 */
public class SideTraceEntryTest {

    @Test
    public void entryGuardRestoresLocals() throws Exception {
        String program = Files.readString(Path.of("src/test/resources/jit/side_trace_entry_types.tscript"));
        String[] keys = {"tscript.jit.threshold", "tscript.jit.threshold2", "tscript.jit.threshold3"};
        for (String key : keys) System.setProperty(key, "2");
        try {
            String output = runtime.TestProjectsAccess.run(Map.of("main.tscript", program), "jit = true");
            Assertions.assertEquals("3622\nexit code: 0\n", output);
        }
        finally {
            for (String key : keys) System.clearProperty(key);
        }
    }
}
