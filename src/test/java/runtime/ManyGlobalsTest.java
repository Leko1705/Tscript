package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/** Modules with more globals than one byte can address (LOAD_GLOBAL and STORE_GLOBAL take two bytes). */
public class ManyGlobalsTest {

    /** {@code const C0 = 0; ... const C<n-1> = n-1;} and {@code function last() { return C<n-1>; }} */
    private static String constants(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("const C").append(i).append(" = ").append(i).append(";\n");
        sb.append("var counter = 0;\n");
        sb.append("function last() { return C").append(n - 1).append("; }\n");
        sb.append("function count() { counter += 1; return counter; }\n");
        return sb.toString();
    }

    @Test
    public void aModuleWithManyGlobals() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("main.tscript", constants(300) + """
                print(C0 + C127 + C128 + C255 + C256 + C299);
                print(last());
                count(); print(count());
                """);
        Assertions.assertEquals("1065\n299\n2\nexit code: 0\n", TestProjects.run(sources));
    }

    @Test
    public void importedGlobalsOfAModuleWithManyGlobals() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("many.tscript", constants(300));
        sources.put("main.tscript", """
                from many import C128, C299, last, count;
                import many;
                print(C128 + C299);
                print(last() + many.C200);
                count(); print(count());
                """);
        Assertions.assertEquals("427\n499\n2\nexit code: 0\n", TestProjects.run(sources));
    }
}
