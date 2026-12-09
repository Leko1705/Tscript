package runtime;

import com.tscript.projectfile.ProjectFile;
import com.tscript.projectfile.ProjectFileRunner;
import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.EvaluationException;
import com.tscript.runtime.debugger.StopEvent;
import com.tscript.runtime.debugger.remote.DebugClient;
import com.tscript.runtime.debugger.remote.Json;
import com.tscript.runtime.debugger.remote.SocketDebugger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Timeout(30)
public class RemoteDebuggerTest {

    @Test
    public void jsonRoundTrip() {
        Map<String, Object> value = new java.util.LinkedHashMap<>();
        value.put("text", "a \"quoted\"\nline\\ \u0001 ü");
        value.put("number", 42L);
        value.put("real", 1.5);
        value.put("list", List.of(true, false, Map.of()));
        value.put("none", null);
        Assertions.assertEquals(value, Json.parse(Json.write(value)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\": }"));
    }

    @Test
    public void anotherProcessControlsTheProgramOverASocket() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", """
                module main;
                function twice(n) {
                    var result = 2 * n;
                    return result;
                }
                var values = [1, 2];
                print(twice(21));
                print("done");
                """));

        SocketDebugger server = new SocketDebugger(0, 10_000, new PrintStream(new ByteArrayOutputStream()));
        AtomicInteger exitCode = new AtomicInteger(-100);
        Thread program = new Thread(() -> exitCode.set(ProjectFileRunner.runDebugTscriptProject(project, server, Set.of())));
        program.start();

        BlockingQueue<Object> events = new LinkedBlockingQueue<>();
        DebugClient client = DebugClient.connect(server.getPort(), 10_000, new Debugger() {
            @Override
            public void onStop(StopEvent event, DebugSession session) {
                events.add(event);
            }

            @Override
            public void onExit(int code) {
                events.add("exit " + code);
            }
        });

        String source = project.getSourcePaths().iterator().next() + "/main.tscript";
        client.setBreakPoints(source, Set.of(BreakPoint.of(source, 4)));
        client.setStopOnUncaughtErrors(true);
        client.run();

        StopEvent stop = (StopEvent) events.poll(10, TimeUnit.SECONDS);
        Assertions.assertNotNull(stop);
        Assertions.assertEquals(StopEvent.Reason.BREAKPOINT, stop.reason());
        Assertions.assertEquals(4, stop.line());
        Assertions.assertTrue(client.isStopped());

        Assertions.assertEquals("main", client.getThreads().get(0).name());
        List<DebugSession.FrameInfo> frames = client.getFrames(stop.threadId());
        Assertions.assertEquals("twice", frames.get(0).name());
        Assertions.assertTrue(frames.get(0).sourceFile().endsWith("main.tscript"));

        List<DebugSession.Variable> variables = client.getVariables(stop.threadId(), 0);
        Assertions.assertEquals(List.of("n", "result", "main"), variables.stream().map(DebugSession.Variable::name).toList());
        DebugSession.Value module = variables.get(2).value();
        DebugSession.Variable array = client.getChildren(module.id()).stream()
                .filter(v -> v.name().equals("values")).findFirst().orElseThrow();
        Assertions.assertEquals(List.of("[0]", "[1]"), client.getChildren(array.value().id()).stream().map(DebugSession.Variable::name).toList());

        Assertions.assertEquals("84", client.evaluate(stop.threadId(), 0, "result * 2").display());
        Assertions.assertThrows(EvaluationException.class, () -> client.evaluate(stop.threadId(), 0, "error(\"x\")"));
        client.setVariable(stop.threadId(), 0, "result", "1");

        client.stepOut(stop.threadId());
        StopEvent step = (StopEvent) events.poll(10, TimeUnit.SECONDS);
        Assertions.assertNotNull(step);
        Assertions.assertEquals(StopEvent.Reason.STEP, step.reason());
        Assertions.assertEquals(8, step.line());

        client.resume();
        Assertions.assertEquals("exit 0", events.poll(10, TimeUnit.SECONDS));
        program.join(10_000);
        Assertions.assertEquals(0, exitCode.get());
        client.close();
    }

    @Test
    public void theProgramEndsWhenTheClientDisconnects() throws Exception {
        ProjectFile project = TestProjects.create(Map.of("main.tscript", """
                module main;
                while true do {
                    var x = 1;
                }
                """));
        SocketDebugger server = new SocketDebugger(0, 10_000, new PrintStream(new ByteArrayOutputStream()));
        AtomicInteger exitCode = new AtomicInteger(-100);
        Thread program = new Thread(() -> exitCode.set(ProjectFileRunner.runDebugTscriptProject(project, server, Set.of())));
        program.start();

        BlockingQueue<StopEvent> stops = new LinkedBlockingQueue<>();
        DebugClient client = DebugClient.connect(server.getPort(), 10_000, (event, session) -> stops.add(event));
        client.run();
        client.pause();
        Assertions.assertEquals(StopEvent.Reason.PAUSE, stops.poll(10, TimeUnit.SECONDS).reason());
        client.close();

        program.join(10_000);
        Assertions.assertFalse(program.isAlive());
        Assertions.assertEquals(1, exitCode.get());
    }
}
