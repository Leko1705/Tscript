package runtime;

import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.EvaluationException;
import com.tscript.runtime.debugger.StopEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

@Timeout(30)
public class DebuggerTest {

    /** What to do at a stop: inspect the session, then continue it (resume, step, ...). */
    interface Handler {
        void handle(StopEvent event, DebugSession session) throws Exception;
    }

    /** Calls the handlers in order, one per stop; resumes if there are no more handlers. */
    static class ScriptedDebugger implements Debugger {

        final List<Handler> handlers;
        final List<String> stops = new ArrayList<>();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Set<BreakPoint> breakPoints;

        ScriptedDebugger(Set<BreakPoint> breakPoints, Handler... handlers) {
            this.breakPoints = breakPoints;
            this.handlers = new ArrayList<>(List.of(handlers));
        }

        @Override
        public void onStart(DebugSession session) {
            breakPoints.forEach(session::addBreakPoint);
        }

        @Override
        public void onStop(StopEvent event, DebugSession session) {
            stops.add(event.reason() + " " + event.module() + ":" + event.line());
            if (handlers.isEmpty()) {
                session.resume();
                return;
            }
            try {
                handlers.remove(0).handle(event, session);
            }
            catch (Throwable t) {
                failure.compareAndSet(null, t);
                session.terminate();
            }
        }
    }

    private static String debug(Map<String, String> sources, ScriptedDebugger debugger) throws IOException {
        ProjectFile project = TestProjects.create(sources);
        String output = TestProjects.captureOutput(() ->
                ProjectFileRunner.runDebugTscriptProject(project, debugger, Set.of()));
        if (debugger.failure.get() != null) {
            throw new AssertionError("handler failed; output:\n" + output, debugger.failure.get());
        }
        return output;
    }

    private static Map<String, String> variables(DebugSession session, long thread, int frame) {
        return session.getVariables(thread, frame).stream()
                .collect(Collectors.toMap(DebugSession.Variable::name, v -> v.value().display(), (a, b) -> a, java.util.LinkedHashMap::new));
    }

    private static Map<String, String> children(DebugSession session, DebugSession.Value value) {
        return session.getChildren(value.id()).stream()
                .collect(Collectors.toMap(DebugSession.Variable::name, v -> v.value().display(), (a, b) -> a, java.util.LinkedHashMap::new));
    }

    private static DebugSession.Value variable(DebugSession session, long thread, int frame, String name) {
        return session.getVariables(thread, frame).stream()
                .filter(v -> v.name().equals(name)).findFirst().orElseThrow().value();
    }

    private static final String PROGRAM = """
            module main;
            var counter = 10;
            class Point {
            public:
                var x; var y;
                constructor(x, y) { this.x = x; this.y = y; }
                function sum() {
                    var s = x + y;
                    return s;
                }
            }
            function twice(n) {
                var result = 2 * n;
                return result;
            }
            var p = Point(1, 2);
            var total = p.sum();
            print(twice(total));
            print("done");
            """;

    @Test
    public void stopsAtBreakpointsAndShowsNamedVariables() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of("main", 9)), (event, session) -> {
            Assertions.assertEquals(StopEvent.Reason.BREAKPOINT, event.reason());
            Assertions.assertEquals(9, event.line());

            List<DebugSession.FrameInfo> frames = session.getFrames(event.threadId());
            Assertions.assertEquals("Point.sum", frames.get(0).name());
            Assertions.assertEquals(9, frames.get(0).line());
            Assertions.assertEquals("main", frames.get(0).module());
            Assertions.assertEquals(17, frames.get(1).line());

            Map<String, String> vars = variables(session, event.threadId(), 0);
            Assertions.assertEquals("3", vars.get("s"), vars.toString());
            Assertions.assertTrue(vars.containsKey("this"), vars.toString());
            Assertions.assertTrue(vars.containsKey("main"), vars.toString());

            Map<String, String> fields = children(session, variable(session, event.threadId(), 0, "this"));
            Assertions.assertEquals("1", fields.get("x"), fields.toString());
            Assertions.assertEquals("2", fields.get("y"), fields.toString());
            Assertions.assertFalse(fields.containsKey("sum"), "methods are no fields: " + fields);

            Map<String, String> globals = children(session, variable(session, event.threadId(), 0, "main"));
            Assertions.assertEquals("10", globals.get("counter"), globals.toString());

            Assertions.assertEquals(List.of(new DebugSession.ThreadInfo(event.threadId(), "main", true)), session.getThreads());
            session.resume();
        });
        String output = debug(Map.of("main.tscript", PROGRAM), debugger);
        Assertions.assertEquals("6\ndone\nexit code: 0\n", output);
        Assertions.assertEquals(List.of("BREAKPOINT main:9"), debugger.stops);
    }

    @Test
    public void stepsOverIntoAndOut() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of("main", 16)),
                (event, session) -> session.stepOver(event.threadId()),   // 16 -> 17
                (event, session) -> session.stepInto(event.threadId()),   // 17 -> sum: 8
                (event, session) -> session.stepOver(event.threadId()),   // 8 -> 9
                (event, session) -> session.stepOut(event.threadId()),    // back in main: 18
                (event, session) -> session.stepInto(event.threadId()),   // twice: 13
                (event, session) -> session.stepOut(event.threadId()),    // 19 (prints 6 first)
                (event, session) -> session.stepOver(event.threadId()));  // end
        String output = debug(Map.of("main.tscript", PROGRAM), debugger);
        Assertions.assertEquals("6\ndone\nexit code: 0\n", output);
        Assertions.assertEquals(List.of(
                "BREAKPOINT main:16", "STEP main:17", "STEP main:8", "STEP main:9",
                "STEP main:18", "STEP main:13", "STEP main:19"), debugger.stops);
    }

    @Test
    public void conditionalBreakpointsStopOnlyIfTheConditionIsTrue() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of("main", 3, "i == 3")), (event, session) -> {
            Assertions.assertEquals("3", variables(session, event.threadId(), 0).get("i"));
            session.resume();
        });
        debug(Map.of("main.tscript", """
                module main;
                for var i in 0:5 do {
                    print(i);
                }
                """), debugger);
        Assertions.assertEquals(List.of("BREAKPOINT main:3"), debugger.stops);
    }

    @Test
    public void evaluatesExpressionsAndSetsVariables() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of("main", 9)), (event, session) -> {
            long thread = event.threadId();
            Assertions.assertEquals("3", session.evaluate(thread, 0, "s").display());
            Assertions.assertEquals("4", session.evaluate(thread, 0, "this.y * 2").display());
            Assertions.assertEquals("13", session.evaluate(thread, 0, "s + counter").display());
            Assertions.assertEquals("\"Point\"", session.evaluate(thread, 0, "\"Point\"").display());
            Assertions.assertEquals("8", session.evaluate(thread, 0, "twice(4)").display(), "functions of the module can be called");
            Assertions.assertEquals("12", session.evaluate(thread, 1, "counter + 2").display(), "evaluates in other frames");

            EvaluationException error = Assertions.assertThrows(EvaluationException.class, () -> session.evaluate(thread, 0, "error(\"bad\")"));
            Assertions.assertEquals("bad", error.getMessage());
            Assertions.assertThrows(EvaluationException.class, () -> session.evaluate(thread, 0, "s +"));
            Assertions.assertThrows(EvaluationException.class, () -> session.evaluate(thread, 0, "unknown"));

            session.setVariable(thread, 0, "s", "s * 100");
            Assertions.assertEquals("300", variables(session, thread, 0).get("s"));
            session.setVariable(thread, 0, "counter", "11");
            session.setChild(variable(session, thread, 0, "this").id(), "x", "5");
            Assertions.assertEquals("5", session.evaluate(thread, 0, "this.x").display());
            session.resume();
        }, (event, session) -> {
            Assertions.fail("evaluated code must not stop at breakpoints: " + event);
        });
        String output = debug(Map.of("main.tscript", PROGRAM), debugger);
        Assertions.assertEquals("600\ndone\nexit code: 0\n", output);
    }

    @Test
    public void stopsAtUncaughtErrorsBeforeTheFramesAreUnwound() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(), (event, session) -> {
            Assertions.assertEquals(StopEvent.Reason.ERROR, event.reason());
            Assertions.assertEquals("boom 7", event.error());
            Assertions.assertEquals(4, event.line());
            List<DebugSession.FrameInfo> frames = session.getFrames(event.threadId());
            Assertions.assertTrue(frames.get(0).isNative(), frames.toString());
            Assertions.assertEquals("error", frames.get(0).name());
            Assertions.assertEquals("fail", frames.get(1).name());
            Assertions.assertEquals("7", variables(session, event.threadId(), 1).get("n"));
            Assertions.assertEquals(List.of(), session.getVariables(event.threadId(), 0));
            session.resume();
        });
        String output = debug(Map.of("main.tscript", """
                module main;
                try error("caught errors do not stop"); catch var e do print(e);
                function fail(n) {
                    error("boom " + n);
                }
                fail(7);
                """), debugger);
        Assertions.assertEquals(List.of("ERROR main:4"), debugger.stops);
        Assertions.assertTrue(output.startsWith("caught errors do not stop\nerror in "), output);
        Assertions.assertTrue(output.endsWith("exit code: 1\n"), output);
    }

    @Test
    public void pausesRunningProgramsAndTerminatesThem() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(), (event, session) -> {
            Assertions.assertEquals(StopEvent.Reason.PAUSE, event.reason());
            Assertions.assertEquals("5", session.evaluate(event.threadId(), 0, "2 + 3").display());
            session.terminate();
        }) {
            @Override
            public void onStart(DebugSession session) {
                Thread pauser = new Thread(() -> {
                    try {
                        Thread.sleep(200);
                    }
                    catch (InterruptedException ignored) {
                    }
                    session.pause();
                });
                pauser.setDaemon(true);
                pauser.start();
            }
        };
        String output = debug(Map.of("main.tscript", """
                module main;
                var i = 0;
                while true do {
                    i = i + 1;
                }
                """), debugger);
        // the loop condition (line 3) and the body (line 4) both start a line on each iteration
        Assertions.assertTrue(List.of(List.of("PAUSE main:3"), List.of("PAUSE main:4")).contains(debugger.stops), debugger.stops.toString());
        Assertions.assertEquals("exit code: 1\n", output);
    }

    @Test
    public void breakpointsInImportedModulesBySourceFile() throws IOException {
        ProjectFile project = TestProjects.create(Map.of(
                "main.tscript", """
                        module main;
                        import lib;
                        print(lib.twice(21));
                        """,
                "lib.tscript", """
                        module lib;
                        function twice(x) {
                            return 2 * x;
                        }
                        """));
        String libSource = project.getSourcePaths().iterator().next() + "/lib.tscript";
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of(libSource, 3)), (event, session) -> {
            Assertions.assertEquals("lib", event.module());
            Assertions.assertTrue(event.sourceFile().endsWith("lib.tscript"), event.sourceFile());
            Assertions.assertEquals("21", variables(session, event.threadId(), 0).get("x"));
            session.resume();
        });
        String output = TestProjects.captureOutput(() -> ProjectFileRunner.runDebugTscriptProject(project, debugger, Set.of()));
        Assertions.assertNull(debugger.failure.get());
        Assertions.assertEquals(List.of("BREAKPOINT lib:3"), debugger.stops);
        Assertions.assertEquals("42\nexit code: 0\n", output);
    }

    @Test
    public void lambdasShowTheirClosures() throws IOException {
        ScriptedDebugger debugger = new ScriptedDebugger(Set.of(BreakPoint.of("main", 3)), (event, session) -> {
            Map<String, String> vars = variables(session, event.threadId(), 0);
            Assertions.assertEquals("2", vars.get("k"), vars.toString());
            Assertions.assertEquals("5", vars.get("x"), vars.toString());
            Assertions.assertEquals("10", session.evaluate(event.threadId(), 0, "k * x").display());
            session.resume();
        });
        String output = debug(Map.of("main.tscript", """
                module main;
                var f = function [k = 2](x) {
                    return x * k;
                };
                print(f(5));
                """), debugger);
        Assertions.assertEquals("10\nexit code: 0\n", output);
    }

    @Test
    public void consoleDebugger() throws IOException {
        String commands = String.join("\n", "b 13", "r", "v", "e n * 10", "bt", "s", "q", "");
        java.io.ByteArrayOutputStream console = new java.io.ByteArrayOutputStream();
        com.tscript.runtime.debugger.ConsoleDebugger debugger = new com.tscript.runtime.debugger.ConsoleDebugger(
                new java.io.ByteArrayInputStream(commands.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                new java.io.PrintStream(console, true, java.nio.charset.StandardCharsets.UTF_8));
        ProjectFile project = TestProjects.create(Map.of("main.tscript", PROGRAM));
        String output = TestProjects.captureOutput(() -> ProjectFileRunner.runDebugTscriptProject(project, debugger, Set.of()));
        String text = console.toString(java.nio.charset.StandardCharsets.UTF_8).replaceAll("\u001B\\[\\d+m", "");
        Assertions.assertTrue(text.contains("stopped (pause) in thread"), text);
        Assertions.assertTrue(text.contains("breakpoint at main:13"), text);
        Assertions.assertTrue(text.contains("stopped (breakpoint)") && text.contains("at main:13"), text);
        Assertions.assertTrue(text.contains("n = 3 (Integer)"), text);
        Assertions.assertTrue(text.contains("30 (Integer)"), text);
        Assertions.assertTrue(text.contains("* 0 twice (main:13)"), text);
        Assertions.assertTrue(text.contains("stopped (step)") && text.contains("at main:14"), text);
        Assertions.assertEquals("exit code: 1\n", output);
    }
}
