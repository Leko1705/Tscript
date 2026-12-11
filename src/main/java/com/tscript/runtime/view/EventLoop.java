package com.tscript.runtime.view;

import com.tscript.runtime.core.TThread;
import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.typing.*;

import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The event handling of setEventHandler, enterEventMode and quitEventMode (one per program).
 * <p>
 * Events are queued when they occur (mouse and keyboard events of the canvas, resizing)
 * and are handled one after the other, only while the program is in event mode. The
 * "timer" event is fired roughly every 20 milliseconds; if handling events takes longer,
 * it is fired only once for that time span (as in the reference implementation).
 */
public final class EventLoop {

    /** The events a handler can be set for. */
    public static final Set<String> EVENTS = Set.of("timer", "canvas.mousemove", "canvas.mouseout",
            "canvas.mousedown", "canvas.mouseup", "canvas.keydown", "canvas.keyup", "canvas.resize");

    public static final long TIMER_PERIOD_MILLIS = 20;

    private static final Map<TscriptVM, EventLoop> loops = Collections.synchronizedMap(new WeakHashMap<>());

    public static EventLoop of(TscriptVM vm) {
        return loops.computeIfAbsent(vm, unused -> new EventLoop());
    }

    private record Event(String name, TObject payload) {
    }

    private final Map<String, TObject> handlers = new HashMap<>();
    private final LinkedBlockingQueue<Event> queue = new LinkedBlockingQueue<>();
    private volatile boolean inEventMode = false;
    private volatile boolean quit = false;
    private volatile TObject result = Null.INSTANCE;

    /** Informed about event mode and finished event handlers (the graphics present finished frames). */
    public interface Listener {
        void eventModeChanged(boolean inEventMode);

        void eventHandled();
    }

    private volatile Listener listener;

    private EventLoop() {
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Sets (or with null removes) the handler of an event. */
    public synchronized void setHandler(String event, TObject handler) {
        if (handler == null || handler == Null.INSTANCE) handlers.remove(event);
        else handlers.put(event, handler);
    }

    public synchronized boolean hasHandler(String event) {
        return handlers.containsKey(event);
    }

    private synchronized TObject handler(String event) {
        return handlers.get(event);
    }

    /** Queues an event; it is dropped if no handler is set for it. Thread safe. */
    public void enqueue(String event, TObject payload) {
        if (!hasHandler(event)) return;
        queue.add(new Event(event, payload == null ? Null.INSTANCE : payload));
    }

    public boolean isInEventMode() {
        return inEventMode;
    }

    /**
     * Handles events until quitEventMode is called (then the queued events are still
     * handled) or the program ends.
     * @return the value passed to quitEventMode, or null if an error was reported
     */
    public TObject enterEventMode(TThread thread) {
        if (inEventMode) {
            thread.reportRuntimeError("enterEventMode can not be called while the program is in event mode");
            return null;
        }
        inEventMode = true;
        quit = false;
        result = Null.INSTANCE;
        Listener l = listener;
        if (l != null) l.eventModeChanged(true);
        try {
            long nextTimer = System.currentTimeMillis() + TIMER_PERIOD_MILLIS;
            while (thread.isRunning()) {
                if (quit) {
                    // handle the queued events, then leave event mode
                    Event event;
                    while ((event = queue.poll()) != null) {
                        if (!dispatch(thread, event)) return null;
                    }
                    return result;
                }
                long now = System.currentTimeMillis();
                if (hasHandler("timer") && now >= nextTimer) {
                    nextTimer = Math.max(nextTimer + TIMER_PERIOD_MILLIS, now + 1);
                    if (!dispatch(thread, new Event("timer", Null.INSTANCE))) return null;
                    continue;
                }
                long wait = hasHandler("timer") ? Math.max(1, nextTimer - now) : 50;
                Event event = queue.poll(wait, TimeUnit.MILLISECONDS);
                if (event != null && !dispatch(thread, event)) return null;
            }
            return result;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return result;
        }
        finally {
            inEventMode = false;
            Listener current = listener;
            if (current != null) current.eventModeChanged(false);
        }
    }

    /** @return false if the handler reported an error */
    private boolean dispatch(TThread thread, Event event) {
        TObject handler = handler(event.name());
        if (handler == null) return true;
        if (!(handler instanceof Callable callable)) return true;
        List<TObject> args = callable.getParameters(thread).count() == 0 ? List.of() : List.of(event.payload());
        boolean ok = thread.call(callable, new ArrayList<>(args)) != null;
        Listener l = listener;
        if (ok && l != null) l.eventHandled();
        return ok;
    }

    public void quitEventMode(TObject value) {
        result = value == null ? Null.INSTANCE : value;
        quit = true;
    }
}
