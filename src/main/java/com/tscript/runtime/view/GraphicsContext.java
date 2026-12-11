package com.tscript.runtime.view;

import java.awt.image.BufferedImage;

import com.tscript.runtime.core.TscriptVM;

import java.awt.GraphicsEnvironment;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The graphics of a program: the canvas, the current drawing target of the canvas
 * functions, the turtle and the display that shows them.
 * <p>
 * The display is chosen when graphics are used first:
 * <ul>
 *     <li>with the system property {@value #VIEW_PORT_PROPERTY} (set by the IDE), the
 *     views are streamed to the IDE (see {@link ViewProtocol}),</li>
 *     <li>in a headless environment nothing is shown (the canvas has a size of 800 x 600),</li>
 *     <li>else the views are shown in a window.</li>
 * </ul>
 */
public final class GraphicsContext {

    public static final String VIEW_PORT_PROPERTY = "tscript.view.port";

    public static final int DEFAULT_WIDTH = 800, DEFAULT_HEIGHT = 600;

    private static final Map<TscriptVM, GraphicsContext> contexts = Collections.synchronizedMap(new WeakHashMap<>());

    public static GraphicsContext of(TscriptVM vm) {
        return contexts.computeIfAbsent(vm, GraphicsContext::new);
    }

    private final TscriptVM vm;
    private final Surface canvas = new Surface(DEFAULT_WIDTH, DEFAULT_HEIGHT);
    private final Turtle turtle = new Turtle();
    private Surface target = null;
    private Display display;

    private GraphicsContext(TscriptVM vm) {
        this.vm = vm;
        canvas.setChangeListener(() -> changed(View.CANVAS));
        events().setListener(new EventLoop.Listener() {
            @Override
            public void eventModeChanged(boolean inEventMode) {
                presentFinishedFrames(inEventMode);
            }

            @Override
            public void eventHandled() {
                boolean present;
                synchronized (GraphicsContext.this) {
                    present = canvasChanged;
                }
                if (present) present();
            }
        });
        // graphics used first while the program is in event mode
        if (events().isInEventMode()) presentFinishedFrames(true);
        turtle.setChangeListener(() -> changed(View.TURTLE));
        vm.addTerminationListener(terminated -> {
            Display d;
            synchronized (this) {
                d = display;
            }
            if (d != null) d.programEnded();
        });
    }

    public TscriptVM vm() {
        return vm;
    }

    public EventLoop events() {
        return EventLoop.of(vm);
    }

    /** The canvas, shown in its view. */
    public Surface canvas() {
        display(View.CANVAS);
        return canvas;
    }

    /** The target of the canvas drawing functions: the canvas or a bitmap. */
    public synchronized Surface target() {
        if (target == null) return canvas();
        return target;
    }

    /** Sets the drawing target, null for the canvas. */
    public synchronized void setTarget(Surface target) {
        this.target = target;
    }

    public Turtle turtle() {
        display(View.TURTLE);
        return turtle;
    }

    Surface canvasSurface() {
        return canvas;
    }

    Turtle turtleSurface() {
        return turtle;
    }

    /*
     * In event mode, displays show the canvas as it is when an event handler has finished
     * (like the reference implementation, where the browser renders between chunks of
     * execution): a handler that clears and redraws the canvas is never shown half drawn.
     */
    private volatile BufferedImage presented = null;
    private boolean presenting = false;
    private boolean canvasChanged = false;

    private void presentFinishedFrames(boolean on) {
        synchronized (this) {
            presenting = on;
            canvasChanged = false;
            if (!on) presented = null;
        }
        if (on) present();
        else notifyDisplay(View.CANVAS);
    }

    private void present() {
        BufferedImage frame = canvas.snapshot();
        synchronized (this) {
            if (!presenting) return;
            presented = frame;
            canvasChanged = false;
        }
        notifyDisplay(View.CANVAS);
    }

    /** The canvas as displays show it: in event mode the last finished frame, else the current content. */
    BufferedImage canvasFrame() {
        BufferedImage frame = presented;
        return frame != null ? frame : canvas.snapshot();
    }

    /** The last finished frame in event mode, else null (displays show the current content). */
    BufferedImage presentedCanvas() {
        return presented;
    }

    private void changed(View view) {
        if (view == View.CANVAS) {
            synchronized (this) {
                if (presenting) {
                    canvasChanged = true;
                    return;
                }
            }
        }
        notifyDisplay(view);
    }

    private void notifyDisplay(View view) {
        Display d;
        synchronized (this) {
            d = display;
        }
        if (d != null) d.changed(view);
    }

    /** Opens the display (if not open yet) and shows the view. */
    public void display(View view) {
        Display d;
        boolean created = false;
        synchronized (this) {
            if (display == null) {
                display = createDisplay();
                created = true;
            }
            d = display;
        }
        if (created || current != view) {
            current = view;
            d.show(view);
        }
    }

    private volatile View current;

    private Display createDisplay() {
        String port = System.getProperty(VIEW_PORT_PROPERTY);
        if (port != null && !port.isBlank()) {
            try {
                return new RemoteDisplay(this, Integer.parseInt(port.trim()));
            }
            catch (Exception e) {
                System.err.println("can not connect to the IDE for the canvas and turtle views: " + e.getMessage());
            }
        }
        if (GraphicsEnvironment.isHeadless()) return new HeadlessDisplay();
        try {
            return new WindowDisplay(this);
        }
        catch (Throwable e) {
            return new HeadlessDisplay();
        }
    }

    /** Called by displays when the visible area of the canvas changed. */
    void canvasResized(int width, int height) {
        if (width == canvas.width() && height == canvas.height()) return;
        canvas.resize(width, height);
        events().enqueue("canvas.resize", EventObjects.resize(width, height));
    }

    /**
     * Waits until all windows that show graphics are closed by the user. The command line
     * runtime calls it at the end of the program, so that the drawings remain visible.
     */
    public static void awaitWindowsClosed() {
        WindowDisplay.awaitAllClosed();
    }

    private static final class HeadlessDisplay implements Display {
        @Override
        public void show(View view) {
        }

        @Override
        public void changed(View view) {
        }

        @Override
        public void programEnded() {
        }
    }
}
