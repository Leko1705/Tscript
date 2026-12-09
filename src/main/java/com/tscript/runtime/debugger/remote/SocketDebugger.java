package com.tscript.runtime.debugger.remote;

import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.EvaluationException;
import com.tscript.runtime.debugger.StopEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * Lets a debugger in another process (e.g. an IDE, see {@link DebugClient}) control the
 * program over a TCP connection, using the {@link Protocol}.
 * <p>
 * Before the program starts, it listens on the given port of the loopback interface and
 * waits for the client to connect and send {@code run}, so that the client can set its
 * breakpoints first.
 */
public final class SocketDebugger implements Debugger {

    private final int port;
    private final long connectTimeoutMillis;
    private final PrintStream log;

    private Socket socket;
    private Writer writer;
    private final CountDownLatch started = new CountDownLatch(1);

    /**
     * @param port the port to listen on; {@code 0} picks a free one (see {@link #getPort()})
     * @param connectTimeoutMillis how long to wait for the client; {@code 0} waits forever
     * @param log receives the address to connect to and errors (e.g. {@code System.err})
     */
    public SocketDebugger(int port, long connectTimeoutMillis, PrintStream log) {
        this.port = port;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.log = log;
    }

    private volatile int boundPort = -1;
    private final CountDownLatch listening = new CountDownLatch(1);

    /** The port it listens on, once it listens (blocks until then). */
    public int getPort() throws InterruptedException {
        listening.await();
        return boundPort;
    }

    @Override
    public void onStart(DebugSession session) {
        try (ServerSocket server = new ServerSocket(port, 1, InetAddress.getLoopbackAddress())) {
            server.setSoTimeout((int) Math.min(Integer.MAX_VALUE, connectTimeoutMillis));
            boundPort = server.getLocalPort();
            listening.countDown();
            log.println("Tscript debugger listening on port " + boundPort);
            socket = server.accept();
        }
        catch (SocketTimeoutException e) {
            log.println("Tscript debugger: no debugger connected; running without");
            return;
        }
        catch (IOException e) {
            listening.countDown();
            log.println("Tscript debugger: can not listen on port " + port + ": " + e.getMessage());
            return;
        }

        try {
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Thread requests = new Thread(() -> serve(reader, session), "tscript-debugger-requests");
            requests.setDaemon(true);
            requests.start();
            // the program starts when the client sent 'run'
            started.await();
        }
        catch (IOException e) {
            log.println("Tscript debugger: connection failed: " + e.getMessage());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void serve(BufferedReader reader, DebugSession session) {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                Map<String, Object> request;
                try {
                    request = Json.parseObject(line);
                }
                catch (IllegalArgumentException e) {
                    log.println("Tscript debugger: invalid request: " + e.getMessage());
                    continue;
                }
                if (EVALUATIONS.contains(request.get("command"))) {
                    // evaluations run Tscript code and may take long: keep accepting requests (e.g. terminate)
                    Map<String, Object> evaluation = request;
                    Thread thread = new Thread(() -> respond(evaluation, session), "tscript-debugger-evaluation");
                    thread.setDaemon(true);
                    thread.start();
                }
                else {
                    respond(request, session);
                }
            }
        }
        catch (IOException ignored) {
            // the client is gone
        }
        // without a client, nobody can continue a stopped program
        started.countDown();
        session.terminate();
    }

    private static final Set<Object> EVALUATIONS = Set.of("evaluate", "setVariable", "setChild");

    private void respond(Map<String, Object> request, DebugSession session) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("id", request.get("id"));
        try {
            response.put("result", handle(request, session));
        }
        catch (EvaluationException e) {
            response.put("error", e.getMessage());
            response.put("evaluation", true);
        }
        catch (RuntimeException e) {
            response.put("error", e.getMessage() == null ? e.toString() : e.getMessage());
        }
        send(response);
    }

    @SuppressWarnings("unchecked")
    private Object handle(Map<String, Object> request, DebugSession session) throws EvaluationException {
        String command = (String) request.get("command");
        if (command == null) throw new IllegalArgumentException("no command");
        return switch (command) {
            case "run" -> {
                started.countDown();
                yield null;
            }
            case "setBreakPoints" -> {
                String location = (String) request.get("location");
                Set<BreakPoint> breakPoints = new LinkedHashSet<>();
                for (Object json : (List<Object>) request.get("breakPoints")) {
                    Map<String, Object> breakPoint = (Map<String, Object>) json;
                    breakPoints.add(BreakPoint.of(location, (int) Protocol.asLong(breakPoint.get("line")),
                            (String) breakPoint.get("condition")));
                }
                session.setBreakPoints(location, breakPoints);
                yield null;
            }
            case "addBreakPoint" -> {
                session.addBreakPoint(Protocol.breakPoint((Map<String, Object>) request.get("breakPoint")));
                yield null;
            }
            case "removeBreakPoint" -> {
                session.removeBreakPoint(Protocol.breakPoint((Map<String, Object>) request.get("breakPoint")));
                yield null;
            }
            case "breakPoints" -> session.getBreakPoints().stream().map(Protocol::breakPoint).toList();
            case "setStopOnUncaughtErrors" -> {
                session.setStopOnUncaughtErrors((Boolean) request.get("stop"));
                yield null;
            }
            case "isStopped" -> session.isStopped();
            case "resume" -> {
                session.resume();
                yield null;
            }
            case "stepOver" -> {
                session.stepOver(threadId(request));
                yield null;
            }
            case "stepInto" -> {
                session.stepInto(threadId(request));
                yield null;
            }
            case "stepOut" -> {
                session.stepOut(threadId(request));
                yield null;
            }
            case "pause" -> {
                session.pause();
                yield null;
            }
            case "terminate" -> {
                session.terminate();
                yield null;
            }
            case "threads" -> session.getThreads().stream().map(Protocol::thread).toList();
            case "frames" -> session.getFrames(threadId(request)).stream().map(Protocol::frame).toList();
            case "variables" -> session.getVariables(threadId(request), frameIndex(request)).stream().map(Protocol::variable).toList();
            case "children" -> session.getChildren(valueId(request)).stream().map(Protocol::variable).toList();
            case "evaluate" -> Protocol.value(session.evaluate(threadId(request), frameIndex(request), (String) request.get("expression")));
            case "setVariable" -> Protocol.value(session.setVariable(threadId(request), frameIndex(request),
                    (String) request.get("name"), (String) request.get("expression")));
            case "setChild" -> Protocol.value(session.setChild(valueId(request),
                    (String) request.get("name"), (String) request.get("expression")));
            default -> throw new IllegalArgumentException("unknown command '" + command + "'");
        };
    }

    private static long threadId(Map<String, Object> request) {
        return Protocol.asLong(request.get("threadId"));
    }

    private static int frameIndex(Map<String, Object> request) {
        return (int) Protocol.asLong(request.get("frameIndex"));
    }

    private static int valueId(Map<String, Object> request) {
        return (int) Protocol.asLong(request.get("valueId"));
    }

    @Override
    public void onStop(StopEvent event, DebugSession session) {
        if (writer == null) {
            // no client: do not keep the program stopped
            session.resume();
            return;
        }
        send(Protocol.stopEvent(event));
    }

    @Override
    public void onExit(int exitCode) {
        if (writer == null) return;
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("event", "exited");
        event.put("exitCode", exitCode);
        send(event);
        try {
            socket.close();
        }
        catch (IOException ignored) {
        }
    }

    private synchronized void send(Map<String, Object> message) {
        try {
            writer.write(Json.write(message));
            writer.write('\n');
            writer.flush();
        }
        catch (IOException e) {
            // the client is gone; the request thread terminates the program
        }
    }
}
