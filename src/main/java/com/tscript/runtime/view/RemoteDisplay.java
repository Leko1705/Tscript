package com.tscript.runtime.view;

import java.io.*;
import java.net.InetAddress;
import java.net.Socket;
import java.util.EnumSet;
import java.util.Set;

/**
 * Streams the views to an IDE (see {@link ViewProtocol}) and receives the input events of
 * the canvas from it. Frames are sent at most every {@value #FRAME_MILLIS} milliseconds.
 */
final class RemoteDisplay implements Display {

    private static final long FRAME_MILLIS = 30;

    private final GraphicsContext context;
    private final Socket socket;
    private final DataOutputStream out;
    private final Set<View> dirty = EnumSet.noneOf(View.class);
    private volatile boolean closed = false;

    RemoteDisplay(GraphicsContext context, int port) throws IOException {
        this.context = context;
        this.socket = new Socket(InetAddress.getLoopbackAddress(), port);
        this.socket.setTcpNoDelay(true);
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        Thread sender = new Thread(this::sendFrames, "tscript-view-sender");
        sender.setDaemon(true);
        sender.start();
        Thread receiver = new Thread(this::receive, "tscript-view-receiver");
        receiver.setDaemon(true);
        receiver.start();
    }

    @Override
    public void show(View view) {
        synchronized (out) {
            try {
                out.writeByte(ViewProtocol.SHOW);
                out.writeByte(ViewProtocol.viewId(view));
                out.flush();
            }
            catch (IOException e) {
                closed = true;
            }
        }
        changed(view);
    }

    @Override
    public void changed(View view) {
        synchronized (dirty) {
            dirty.add(view);
            dirty.notifyAll();
        }
    }

    @Override
    public void programEnded() {
        sendDirtyFrames();
        synchronized (out) {
            try {
                out.writeByte(ViewProtocol.ENDED);
                out.flush();
            }
            catch (IOException ignored) {
            }
        }
        closed = true;
        try {
            socket.close();
        }
        catch (IOException ignored) {
        }
    }

    private void sendFrames() {
        while (!closed) {
            synchronized (dirty) {
                while (dirty.isEmpty() && !closed) {
                    try {
                        dirty.wait();
                    }
                    catch (InterruptedException e) {
                        return;
                    }
                }
            }
            sendDirtyFrames();
            try {
                Thread.sleep(FRAME_MILLIS);
            }
            catch (InterruptedException e) {
                return;
            }
        }
    }

    private void sendDirtyFrames() {
        Set<View> views;
        synchronized (dirty) {
            views = EnumSet.copyOf(dirty.isEmpty() ? EnumSet.noneOf(View.class) : dirty);
            dirty.clear();
        }
        for (View view : views) {
            var image = view == View.CANVAS ? context.canvasSurface().snapshot() : context.turtleSurface().snapshot();
            synchronized (out) {
                try {
                    ViewProtocol.writeFrame(out, view, image);
                    out.flush();
                }
                catch (IOException e) {
                    closed = true;
                }
            }
        }
    }

    private void receive() {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            while (!closed) {
                byte type = in.readByte();
                switch (type) {
                    case ViewProtocol.RESIZE -> context.canvasResized(in.readInt(), in.readInt());
                    case ViewProtocol.MOUSE -> {
                        byte kind = in.readByte();
                        int x = in.readInt(), y = in.readInt();
                        byte button = in.readByte();
                        int buttons = in.readInt();
                        byte modifiers = in.readByte();
                        EventLoop events = context.events();
                        switch (kind) {
                            case ViewProtocol.MOUSE_MOVE -> events.enqueue("canvas.mousemove", EventObjects.mouseMove(x, y, buttons, modifiers));
                            case ViewProtocol.MOUSE_DOWN -> events.enqueue("canvas.mousedown", EventObjects.mouseButton(x, y, button, buttons, modifiers));
                            case ViewProtocol.MOUSE_UP -> events.enqueue("canvas.mouseup", EventObjects.mouseButton(x, y, button, buttons, modifiers));
                            default -> events.enqueue("canvas.mouseout", null);
                        }
                    }
                    case ViewProtocol.KEY -> {
                        byte kind = in.readByte();
                        String key = in.readUTF();
                        byte modifiers = in.readByte();
                        context.events().enqueue(kind == ViewProtocol.KEY_DOWN ? "canvas.keydown" : "canvas.keyup",
                                EventObjects.keyboard(key, modifiers));
                    }
                    default -> throw new IOException("unknown message " + type);
                }
            }
        }
        catch (IOException e) {
            closed = true;
        }
    }
}
