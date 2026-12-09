package compiler.impl;

import com.tscript.compiler.tools.SupportedTools;
import com.tscript.compiler.tools.ToolFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The compiler stores the names of local variables and the source file as debug info. */
public class DebugInfoTest {

    private static String inspect(String code, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ToolFactory.loadTool(SupportedTools.TSCRIPT_BC_INSPECTOR)
                .run(new ByteArrayInputStream(code.getBytes(StandardCharsets.UTF_8)), out, args);
        return out.toString(StandardCharsets.UTF_8);
    }

    /** The local variable entries of the named function: "slot name [start, end)". */
    private static List<String> locals(String inspection, String function) {
        int start = inspection.indexOf(" " + function + " stack=");
        Assertions.assertTrue(start >= 0, inspection);
        int end = inspection.indexOf("\n\n", start);
        String section = inspection.substring(start, end < 0 ? inspection.length() : end);
        List<String> locals = new ArrayList<>();
        Matcher m = Pattern.compile("\\t\\t(\\d+ \\w+ \\[\\d+, \\d+\\))").matcher(section);
        while (m.find()) locals.add(m.group(1));
        return locals;
    }

    @Test
    public void parametersAndVariablesAreNamed() {
        String inspection = inspect("""
                function f(a, b = 1) {
                    var x = a + b;
                    for var i in 0:3 do {
                        var y = i;
                    }
                    try error("e"); catch var e do print(e);
                    {
                        var z = 2;
                    }
                    return x;
                }
                """);
        List<String> locals = locals(inspection, "f");
        List<String> names = locals.stream().map(l -> l.split(" ")[1]).toList();
        Assertions.assertTrue(names.containsAll(List.of("a", "b", "x", "i", "y", "e", "z")), locals.toString());

        // parameters are visible from the start of the function
        Assertions.assertTrue(locals.stream().anyMatch(l -> l.matches("0 a \\[\\d+, \\d+\\)")), locals.toString());

        // y and z live in sibling blocks: their ranges do not overlap even if their slots are the same
        int[] y = range(locals, "y"), z = range(locals, "z");
        Assertions.assertTrue(y[1] <= z[0] || z[1] <= y[0], locals.toString());
        // i is visible in the loop body, around y
        int[] i = range(locals, "i");
        Assertions.assertTrue(i[0] <= y[0] && y[1] <= i[1], locals.toString());
    }

    @Test
    public void globalsAreNoLocals() {
        String inspection = inspect("""
                var g = 1;
                if g == 1 then {
                    var l = 2;
                }
                """);
        List<String> names = locals(inspection, "__main__").stream().map(l -> l.split(" ")[1]).toList();
        Assertions.assertEquals(List.of("l"), names);
    }

    @Test
    public void theSourceFileIsStored() {
        Assertions.assertTrue(inspect("print(1);", "--source", "/src/main.tscript").contains("source: /src/main.tscript"));
        Assertions.assertFalse(inspect("print(1);").contains("source:"));
    }

    private static int[] range(List<String> locals, String name) {
        for (String local : locals) {
            String[] parts = local.split(" ");
            if (parts[1].equals(name)) {
                return new int[]{
                        Integer.parseInt(parts[2].substring(1, parts[2].length() - 1)),
                        Integer.parseInt(parts[3].substring(0, parts[3].length() - 1))};
            }
        }
        throw new AssertionError(name + " not in " + locals);
    }
}
