package com.tscript.runtime.debugger.remote;

import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.Debugger;
import com.tscript.runtime.debugger.EvaluationException;
import com.tscript.runtime.debugger.StopEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The client side of a {@link SocketDebugger}: a {@link DebugSession} of a program running
 * in another process. Events are passed to a {@link Debugger} on a thread of the client,
 * one at a time, so the debugger may call the session while handling them.
 * <p>
 * Connect, set breakpoints, then call {@link #run()} to start the program.
 */
public final class DebugClient implements DebugSession, Closeable {

    private final Socket socket;
    private final Writer writer;
    private final Debugger debugger;
    private final AtomicLong nextId = new AtomicLong(1);
    private final Map<Long, CompletableFuture<Map<String, Object>>> pending = new ConcurrentHashMap<>();
    private final ExecutorService events = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "tscript-debug-client-events");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<BreakPoint> breakPoints = ConcurrentHashMap.newKeySet();
    private volatile boolean stopped = false;
    private volatile boolean closed = false;

    private DebugClient(Socket socket, Debugger debugger) throws IOException {
        this.socket = socket;
        this.debugger = debugger;
        this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        Thread thread = new Thread(() -> read(reader), "tscript-debug-client");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Connects to a program started in debug mode on this machine, retrying until it
     * listens or the timeout expires.
     */
    public static DebugClient connect(int port, long timeoutMillis, Debugger debugger) throws IOException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (true) {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 1000);
                return new DebugClient(socket, debugger);
            }
            catch (IOException e) {
                socket.close();
                if (System.currentTimeMillis() > deadline) throw e;
                try {
                    Thread.sleep(50);
                }
                catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted", ie);
                }
            }
        }
    }

    private void read(BufferedReader reader) {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                Map<String, Object> message;
                try {
                    message = Json.parseObject(line);
                }
                catch (IllegalArgumentException e) {
                    continue;
                }
                Object event = message.get("event");
                if (event == null) {
                    CompletableFuture<Map<String, Object>> response = pending.remove(Protocol.asLong(message.get("id")));
                    if (response != null) response.complete(message);
                }
                else if (event.equals("stopped")) {
                    StopEvent stop = Protocol.stopEvent(message);
                    stopped = true;
                    events.execute(() -> debugger.onStop(stop, this));
                }
                else if (event.equals("exited")) {
                    int exitCode = (int) Protocol.asLong(message.get("exitCode"));
                    stopped = false;
                    events.execute(() -> debugger.onExit(exitCode));
                }
            }
        }
        catch (IOException ignored) {
            // closed
        }
        finally {
            closed = true;
            IOException gone = new IOException("the program ended");
            pending.values().forEach(future -> future.completeExceptionally(gone));
            pending.clear();
        }
    }

    /** Starts the program (it waits for this after the client connected). */
    public void run() {
        request("run", Map.of());
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() throws IOException {
        closed = true;
        events.shutdown();
        socket.close();
    }

    // ------------------------------------------------------------------ requests

    private Object request(String command, Map<String, Object> arguments) {
        try {
            return call(command, arguments);
        }
        catch (EvaluationException e) {
            throw new IllegalStateException(e.getMessage());
        }
    }

    private Object call(String command, Map<String, Object> arguments) throws EvaluationException {
        if (closed) throw new IllegalStateException("the program ended");
        long id = nextId.getAndIncrement();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("id", id);
        request.put("command", command);
        request.putAll(arguments);
        CompletableFuture<Map<String, Object>> response = new CompletableFuture<>();
        pending.put(id, response);
        try {
            synchronized (writer) {
                writer.write(Json.write(request));
                writer.write('\n');
                writer.flush();
            }
            Map<String, Object> message = response.get();
            Object error = message.get("error");
            if (error != null) {
                if (Boolean.TRUE.equals(message.get("evaluation"))) throw new EvaluationException((String) error);
                throw new IllegalStateException((String) error);
            }
            return message.get("result");
        }
        catch (IOException e) {
            pending.remove(id);
            throw new IllegalStateException("the program ended", e);
        }
        catch (ExecutionException e) {
            throw new IllegalStateException("the program ended", e.getCause());
        }
        catch (InterruptedException e) {
            pending.remove(id);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }

    private static Map<String, Object> args(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }

    @Override
    public void addBreakPoint(BreakPoint breakPoint) {
        breakPoints.remove(breakPoint);
        breakPoints.add(breakPoint);
        request("addBreakPoint", args("breakPoint", Protocol.breakPoint(breakPoint)));
    }

    @Override
    public void removeBreakPoint(BreakPoint breakPoint) {
        breakPoints.remove(breakPoint);
        request("removeBreakPoint", args("breakPoint", Protocol.breakPoint(breakPoint)));
    }

    @Override
    public void setBreakPoints(String location, Set<BreakPoint> breakPoints) {
        this.breakPoints.removeIf(b -> b.location.equals(location));
        this.breakPoints.addAll(breakPoints);
        List<Map<String, Object>> json = breakPoints.stream().map(Protocol::breakPoint).toList();
        request("setBreakPoints", args("location", location, "breakPoints", json));
    }

    @Override
    public Set<BreakPoint> getBreakPoints() {
        return new HashSet<>(breakPoints);
    }

    @Override
    public void setStopOnUncaughtErrors(boolean stop) {
        request("setStopOnUncaughtErrors", args("stop", stop));
    }

    @Override
    public boolean isStopped() {
        return stopped;
    }

    @Override
    public void resume() {
        stopped = false;
        request("resume", Map.of());
    }

    @Override
    public void stepOver(long threadId) {
        stopped = false;
        request("stepOver", args("threadId", threadId));
    }

    @Override
    public void stepInto(long threadId) {
        stopped = false;
        request("stepInto", args("threadId", threadId));
    }

    @Override
    public void stepOut(long threadId) {
        stopped = false;
        request("stepOut", args("threadId", threadId));
    }

    @Override
    public void pause() {
        request("pause", Map.of());
    }

    @Override
    public void terminate() {
        if (closed) return;
        try {
            request("terminate", Map.of());
        }
        catch (IllegalStateException ignored) {
            // already ended
        }
    }

    @Override
    public List<ThreadInfo> getThreads() {
        return Protocol.list(request("threads", Map.of()), Protocol::thread);
    }

    @Override
    public List<FrameInfo> getFrames(long threadId) {
        return Protocol.list(request("frames", args("threadId", threadId)), Protocol::frame);
    }

    @Override
    public List<Variable> getVariables(long threadId, int frameIndex) {
        return Protocol.list(request("variables", args("threadId", threadId, "frameIndex", frameIndex)), Protocol::variable);
    }

    @Override
    public List<Variable> getChildren(int valueId) {
        return Protocol.list(request("children", args("valueId", valueId)), Protocol::variable);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Value evaluate(long threadId, int frameIndex, String expression) throws EvaluationException {
        return Protocol.value((Map<String, Object>) call("evaluate",
                args("threadId", threadId, "frameIndex", frameIndex, "expression", expression)));
    }

    @Override
    @SuppressWarnings("unchecked")
    public Value setVariable(long threadId, int frameIndex, String name, String expression) throws EvaluationException {
        return Protocol.value((Map<String, Object>) call("setVariable",
                args("threadId", threadId, "frameIndex", frameIndex, "name", name, "expression", expression)));
    }

    @Override
    @SuppressWarnings("unchecked")
    public Value setChild(int valueId, String name, String expression) throws EvaluationException {
        return Protocol.value((Map<String, Object>) call("setChild",
                args("valueId", valueId, "name", name, "expression", expression)));
    }
}
