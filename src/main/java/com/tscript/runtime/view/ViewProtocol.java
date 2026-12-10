package com.tscript.runtime.view;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The protocol between a running program and an IDE that shows its canvas and turtle.
 * The IDE listens on a local port and passes it to the program with the system property
 * {@code tscript.view.port}; the program connects when it uses graphics first.
 * <p>
 * Messages are written with {@link DataOutputStream}, each starts with its type:
 * <pre>
 * program to IDE:
 *   FRAME   byte view (0 canvas, 1 turtle), int width, int height, int length, deflated ARGB pixels
 *   SHOW    byte view
 *   ENDED
 * IDE to program:
 *   RESIZE  int width, int height                      (visible size of the canvas)
 *   MOUSE   byte kind (0 move, 1 down, 2 up, 3 out), int x, int y, byte button, int buttons, byte modifiers
 *   KEY     byte kind (0 down, 1 up), UTF key, byte modifiers
 * </pre>
 */
public final class ViewProtocol {

    private ViewProtocol() {
    }

    public static final byte FRAME = 1, SHOW = 2, ENDED = 3;
    public static final byte RESIZE = 11, MOUSE = 12, KEY = 13;

    public static final byte MOUSE_MOVE = 0, MOUSE_DOWN = 1, MOUSE_UP = 2, MOUSE_OUT = 3;
    public static final byte KEY_DOWN = 0, KEY_UP = 1;

    public static int viewId(View view) {
        return view == View.CANVAS ? 0 : 1;
    }

    public static View view(int id) {
        return id == 0 ? View.CANVAS : View.TURTLE;
    }

    public static void writeFrame(DataOutputStream out, View view, BufferedImage image) throws IOException {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            for (int pixel : pixels) data.writeInt(pixel);
        }
        out.writeByte(FRAME);
        out.writeByte(viewId(view));
        out.writeInt(width);
        out.writeInt(height);
        out.writeInt(bytes.size());
        bytes.writeTo(out);
    }

    /** Reads the rest of a FRAME message (after its type). */
    public static Frame readFrame(DataInputStream in) throws IOException {
        View view = view(in.readByte());
        int width = in.readInt();
        int height = in.readInt();
        byte[] compressed = new byte[in.readInt()];
        in.readFully(compressed);
        int[] pixels = new int[width * height];
        try (DataInputStream data = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(compressed)))) {
            for (int i = 0; i < pixels.length; i++) pixels[i] = data.readInt();
        }
        BufferedImage image = new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
        if (width > 0 && height > 0) image.setRGB(0, 0, width, height, pixels, 0, width);
        return new Frame(view, image);
    }

    public record Frame(View view, BufferedImage image) {
    }
}
