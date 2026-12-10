package com.tscript.intellij.graphics;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.tscript.runtime.view.View;
import com.tscript.runtime.view.ViewProtocol;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shows the canvas and the turtle of running Tscript programs in the "Tscript Graphics" tool
 * window. The service listens on a local port that the run configuration passes to the
 * program ({@code -Dtscript.view.port}); the program connects when it uses graphics first,
 * streams its views and receives the mouse and keyboard events of the canvas (see
 * {@link ViewProtocol}).
 */
@Service(Service.Level.PROJECT)
public final class TscriptGraphicsService implements Disposable {

    private static final Logger LOG = Logger.getInstance(TscriptGraphicsService.class);
    public static final String TOOL_WINDOW_ID = "Tscript Graphics";

    /** Notified on the EDT when a view or the state changed. */
    public interface Listener {
        void changed();
    }

    private final Project project;
    private ServerSocket server;
    private volatile Socket connection;
    private volatile DataOutputStream out;
    private final Map<View, BufferedImage> images = new EnumMap<>(View.class);
    private volatile View shown = View.CANVAS;
    private volatile String status = "Run a Tscript program that uses canvas or turtle.";
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile int canvasWidth = 800, canvasHeight = 600;

    public TscriptGraphicsService(@NotNull Project project) {
        this.project = project;
    }

    public static TscriptGraphicsService getInstance(@NotNull Project project) {
        return project.getService(TscriptGraphicsService.class);
    }

    /** The port programs connect to (the server is started on first use). */
    public synchronized int getPort() throws IOException {
        if (server == null || server.isClosed()) {
            server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
            ServerSocket listening = server;
            ApplicationManager.getApplication().executeOnPooledThread(() -> accept(listening));
        }
        return server.getLocalPort();
    }

    public void addListener(@NotNull Listener listener, @NotNull Disposable parent) {
        listeners.add(listener);
        com.intellij.openapi.util.Disposer.register(parent, () -> listeners.remove(listener));
    }

    public synchronized @Nullable BufferedImage getImage(@NotNull View view) {
        return images.get(view);
    }

    public @NotNull View getShownView() {
        return shown;
    }

    public @NotNull String getStatus() {
        return status;
    }

    private void accept(ServerSocket listening) {
        while (!listening.isClosed()) {
            try {
                Socket socket = listening.accept();
                socket.setTcpNoDelay(true);
                // a new program replaces the previous one
                closeConnection();
                synchronized (this) {
                    images.clear();
                    connection = socket;
                    out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                }
                status = "Program running";
                sendResize(canvasWidth, canvasHeight);
                fireChanged();
                ApplicationManager.getApplication().executeOnPooledThread(() -> read(socket));
            }
            catch (IOException e) {
                if (!listening.isClosed()) LOG.debug("Tscript graphics connection failed", e);
            }
        }
    }

    private void read(Socket socket) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            while (true) {
                byte type = in.readByte();
                switch (type) {
                    case ViewProtocol.FRAME -> {
                        ViewProtocol.Frame frame = ViewProtocol.readFrame(in);
                        synchronized (this) {
                            if (connection != socket) continue;
                            images.put(frame.view(), frame.image());
                        }
                        fireChanged();
                    }
                    case ViewProtocol.SHOW -> {
                        View view = ViewProtocol.view(in.readByte());
                        shown = view;
                        showToolWindow();
                        fireChanged();
                    }
                    case ViewProtocol.ENDED -> {
                        status = "Program finished";
                        fireChanged();
                        return;
                    }
                    default -> throw new IOException("unknown message " + type);
                }
            }
        }
        catch (IOException e) {
            if (connection == socket) {
                status = "Program finished";
                fireChanged();
            }
        }
    }

    private void showToolWindow() {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (project.isDisposed()) return;
            ToolWindow window = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID);
            if (window != null && !window.isVisible()) window.show();
        });
    }

    private void fireChanged() {
        ApplicationManager.getApplication().invokeLater(() -> {
            for (Listener listener : listeners) listener.changed();
        });
    }

    /* ---------------- events of the canvas, sent to the program ---------------- */

    public void sendResize(int width, int height) {
        canvasWidth = width;
        canvasHeight = height;
        send(o -> {
            o.writeByte(ViewProtocol.RESIZE);
            o.writeInt(width);
            o.writeInt(height);
        });
    }

    public void sendMouse(byte kind, int x, int y, int button, int buttons, int modifiers) {
        send(o -> {
            o.writeByte(ViewProtocol.MOUSE);
            o.writeByte(kind);
            o.writeInt(x);
            o.writeInt(y);
            o.writeByte(button);
            o.writeInt(buttons);
            o.writeByte(modifiers);
        });
    }

    public void sendKey(byte kind, String key, int modifiers) {
        send(o -> {
            o.writeByte(ViewProtocol.KEY);
            o.writeByte(kind);
            o.writeUTF(key);
            o.writeByte(modifiers);
        });
    }

    private interface Message {
        void write(DataOutputStream out) throws IOException;
    }

    private void send(Message message) {
        DataOutputStream stream = out;
        if (stream == null) return;
        synchronized (stream) {
            try {
                message.write(stream);
                stream.flush();
            }
            catch (IOException e) {
                // the program ended
            }
        }
    }

    private synchronized void closeConnection() {
        if (connection != null) {
            try {
                connection.close();
            }
            catch (IOException ignored) {
            }
        }
        connection = null;
        out = null;
    }

    @Override
    public synchronized void dispose() {
        closeConnection();
        if (server != null) {
            try {
                server.close();
            }
            catch (IOException ignored) {
            }
        }
    }
}
