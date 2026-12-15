package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * switch statements: case values that need name resolution, break in every branch,
 * and the checks that keep break and continue from crossing function boundaries.
 */
public class SwitchTest {

    private static String run(String program, String... toml) throws IOException {
        return TestProjects.run(Map.of("main.tscript", program), toml);
    }

    private static void assertPrints(String expected, String program, String... toml) throws IOException {
        Assertions.assertEquals(expected + "exit code: 0\n", run(program, toml));
    }

    private static void assertCompileError(String message, String program) throws IOException {
        String output = run(program);
        Assertions.assertTrue(output.contains(message), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void enumConstantsAsCaseValues() throws IOException {
        assertPrints("""
                Unknown
                """, """
                enum Color {
                    RED,
                    GREEN,
                    BLUE
                }

                switch Color.BLUE then {
                    case Color.RED do print("RED");
                    default print("Unknown");
                }
                """);
        assertPrints("""
                RED
                BLUE
                other
                """, """
                enum Color { RED, GREEN, BLUE }
                function name(c) {
                    var n = null;
                    switch c then {
                        case Color.RED do { n = "RED"; break; }
                        case Color.BLUE do { n = "BLUE"; break; }
                        default n = "other";
                    }
                    return n;
                }
                print(name(Color.RED));
                print(name(Color.BLUE));
                print(name(Color.GREEN));
                """);
    }

    @Test
    public void variablesAndCallsAsCaseValues() throws IOException {
        assertPrints("""
                local
                global
                call
                """, """
                var g = 2;
                function three() { return 3; }
                function f(x) {
                    var l = 1;
                    switch x then {
                        case l do { print("local"); break; }
                        case g do { print("global"); break; }
                        case three() do { print("call"); break; }
                    }
                }
                f(1); f(2); f(3);
                """);
    }

    @Test
    public void breakInDefaultOutsideALoop() throws IOException {
        assertPrints("""
                a
                c
                d
                e
                """, """
                switch 5 then {
                    case 1 do print("one");
                    default { print("a"); break; print("b"); }
                }
                print("c");
                switch 5 then {
                    default { print("d"); break; print("x"); }
                }
                print("e");
                """);
    }

    @Test
    public void breakInDefaultInsideALoopEndsOnlyTheSwitch() throws IOException {
        assertPrints("""
                [0,1,2]
                [0,1,2]
                """, """
                var a = [];
                for var i in 0:3 do {
                    switch i then {
                        case 7 do print("seven");
                        default { break; a.push("x"); }
                    }
                    a.push(i);
                }
                print(a);
                var b = [];
                for var i in 0:3 do {
                    switch i then { default { break; } }
                    b.push(i);
                }
                print(b);
                """);
    }

    @Test
    public void continueInADefaultOnlySwitch() throws IOException {
        assertPrints("""
                [0,2]
                """, """
                var a = [];
                for var i in 0:3 do {
                    switch i then { default { if i == 1 then continue; } }
                    a.push(i);
                }
                print(a);
                """);
    }

    @Test
    public void switchValueIsEvaluatedEvenWithoutCases() throws IOException {
        assertPrints("""
                eval
                eval
                d
                """, """
                function f() { print("eval"); return 1; }
                switch f() then { }
                switch f() then { default print("d"); }
                """);
    }

    @Test
    public void breakInDefaultUnderJit() throws IOException {
        assertPrints("""
                [6000,3000]
                """, """
                function f() {
                    var s = 0; var t = 0;
                    for var i in 0:3000 do {
                        switch i % 2 then {
                            case 0 do { s += 4; break; }
                            default { s += 0; break; }
                        }
                        switch i then { default { t += 1; break; } }
                    }
                    return [s, t];
                }
                var r = null;
                for var n in 0:50 do r = f();
                print(r);
                """, "jit = true");
    }

    @Test
    public void breakInsideALambdaInACaseIsRejected() throws IOException {
        assertCompileError("can not break out of loop", """
                switch 1 then {
                    case 1 do { var f = function() { break; }; }
                }
                """);
        assertCompileError("can not break out of loop", """
                switch 1 then {
                    default { var f = function() { break; }; }
                }
                """);
    }

    @Test
    public void breakAndContinueInsideANestedFunctionInALoopAreRejected() throws IOException {
        assertCompileError("can not break out of loop", """
                for var i in 0:3 do {
                    function f() { break; }
                }
                """);
        assertCompileError("can not continue out of loop", """
                while true do {
                    var f = function() { continue; };
                }
                """);
        assertCompileError("can not break out of loop", """
                for var i in 0:3 do {
                    switch i then { case 1 do { function g() { break; } } }
                }
                """);
    }

    @Test
    public void breakAfterALambdaInALoopIsAllowed() throws IOException {
        assertPrints("""
                0
                """, """
                for var i in 0:3 do {
                    var f = function[i]() { return i; };
                    print(f());
                    break;
                }
                """);
    }
}
