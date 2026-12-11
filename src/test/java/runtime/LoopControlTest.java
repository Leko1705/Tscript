package runtime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * break and continue must leave the operand stack as the loop/switch found it:
 * a for loop keeps its iterator and a switch its value on the stack.
 */
public class LoopControlTest {

    @Test
    public void breakOutOfForLoopPopsTheIterator() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                function f(lines, keys) {
                    var next = null;
                    for var i in 0:keys.size() do {
                        if keys[i] == "1" then { next = keys[i]; break; }
                    }
                    for var k in 0:2 do { for var j in [1, 2, 3] do { if j == 2 then break; } }
                    lines[lines.size()-1] += next;
                    return lines;
                }
                var r = null;
                for var n in 0:100 do r = f(["a"], ["x", "1", "y"]);
                print(r);
                """));
        Assertions.assertEquals("[a1]\nexit code: 0\n", output);
    }

    @Test
    public void breakAndContinueInsideSwitch() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                function g() {
                    var out = [];
                    for var i in 0:4 do {
                        switch i then {
                            case 1 do { out.push("one"); continue; }
                            case 2 do { out.push("two"); break; }
                            default { out.push("d" + i); }
                        }
                        out.push("after" + i);
                    }
                    return out;
                }
                var r = null;
                for var n in 0:100 do r = g();
                print(r);
                var w = 0;
                while w < 3 do { switch w then { case 1 do { w += 1; continue; } } w += 1; }
                print(w);
                """));
        Assertions.assertEquals("[d0,after0,one,two,after2,d3,after3]\n3\nexit code: 0\n", output);
    }

    @Test
    public void tryCatchInsideLoops() throws IOException {
        String output = TestProjects.run(Map.of("main.tscript", """
                for var x in [1, 2, 3] do { try { error("x"); } catch var e do { print(x); } }
                print([1, 2, (function() { try { error("y"); } catch var e do { return 3; } })()]);
                for var i in 0:3 do {
                    try { try { if i == 1 then continue; if i == 2 then break; print("body" + i); } catch var e do {} }
                    catch var e do {}
                }
                var w = 0;
                while w < 4 do { w += 1; try { switch w then { case 2 do continue; } print("w" + w); } catch var e do {} }
                try { error("real error"); } catch var e do print("caught: " + e);
                """));
        Assertions.assertEquals("1\n2\n3\n[1,2,3]\nbody0\nw1\nw3\nw4\ncaught: real error\nexit code: 0\n", output);
    }
}
