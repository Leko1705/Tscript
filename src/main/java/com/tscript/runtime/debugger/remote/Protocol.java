package com.tscript.runtime.debugger.remote;

import com.tscript.runtime.debugger.BreakPoint;
import com.tscript.runtime.debugger.DebugSession;
import com.tscript.runtime.debugger.StopEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The debugger protocol: one JSON object per line, in both directions.
 * <ul>
 *     <li>requests (client to VM): {@code {"id": 1, "command": "frames", "threadId": 1}}</li>
 *     <li>responses: {@code {"id": 1, "result": ...}} or {@code {"id": 1, "error": "message"}}</li>
 *     <li>events (VM to client): {@code {"event": "stopped", ...}} and {@code {"event": "exited", "exitCode": 0}}</li>
 * </ul>
 * The commands are the methods of {@link DebugSession} (see {@link SocketDebugger}), plus
 * {@code run}, which starts the program once the client set its breakpoints.
 */
public final class Protocol {

    private Protocol() {
    }

    static Map<String, Object> stopEvent(StopEvent event) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("event", "stopped");
        json.put("threadId", event.threadId());
        json.put("reason", event.reason().name());
        json.put("module", event.module());
        json.put("sourceFile", event.sourceFile());
        json.put("line", event.line());
        json.put("error", event.error());
        return json;
    }

    static StopEvent stopEvent(Map<String, Object> json) {
        return new StopEvent(asLong(json.get("threadId")), StopEvent.Reason.valueOf((String) json.get("reason")),
                (String) json.get("module"), (String) json.get("sourceFile"), (int) asLong(json.get("line")),
                (String) json.get("error"));
    }

    static Map<String, Object> thread(DebugSession.ThreadInfo thread) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", thread.id());
        json.put("name", thread.name());
        json.put("stopped", thread.stopped());
        return json;
    }

    static DebugSession.ThreadInfo thread(Map<String, Object> json) {
        return new DebugSession.ThreadInfo(asLong(json.get("id")), (String) json.get("name"), (Boolean) json.get("stopped"));
    }

    static Map<String, Object> frame(DebugSession.FrameInfo frame) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("index", frame.index());
        json.put("name", frame.name());
        json.put("module", frame.module());
        json.put("sourceFile", frame.sourceFile());
        json.put("line", frame.line());
        json.put("native", frame.isNative());
        return json;
    }

    static DebugSession.FrameInfo frame(Map<String, Object> json) {
        return new DebugSession.FrameInfo((int) asLong(json.get("index")), (String) json.get("name"),
                (String) json.get("module"), (String) json.get("sourceFile"), (int) asLong(json.get("line")),
                (Boolean) json.get("native"));
    }

    static Map<String, Object> value(DebugSession.Value value) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", value.id());
        json.put("type", value.type());
        json.put("display", value.display());
        return json;
    }

    static DebugSession.Value value(Map<String, Object> json) {
        return new DebugSession.Value((int) asLong(json.get("id")), (String) json.get("type"), (String) json.get("display"));
    }

    static Map<String, Object> variable(DebugSession.Variable variable) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("name", variable.name());
        json.put("kind", variable.kind().name());
        json.put("value", value(variable.value()));
        return json;
    }

    @SuppressWarnings("unchecked")
    static DebugSession.Variable variable(Map<String, Object> json) {
        return new DebugSession.Variable((String) json.get("name"),
                DebugSession.Variable.Kind.valueOf((String) json.get("kind")),
                value((Map<String, Object>) json.get("value")));
    }

    static Map<String, Object> breakPoint(BreakPoint breakPoint) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("location", breakPoint.location);
        json.put("line", breakPoint.line);
        json.put("condition", breakPoint.condition);
        return json;
    }

    static BreakPoint breakPoint(Map<String, Object> json) {
        return BreakPoint.of((String) json.get("location"), (int) asLong(json.get("line")), (String) json.get("condition"));
    }

    @SuppressWarnings("unchecked")
    static <T> List<T> list(Object json, java.util.function.Function<Map<String, Object>, T> converter) {
        List<T> list = new ArrayList<>();
        for (Object element : (List<Object>) json) list.add(converter.apply((Map<String, Object>) element));
        return list;
    }

    static long asLong(Object json) {
        if (json == null) throw new IllegalArgumentException("number expected");
        return ((Number) json).longValue();
    }
}
