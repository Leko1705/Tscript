package com.tscript.runtime.view;

import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;

/**
 * The turtle of the reference implementation: it starts at the origin of a coordinate
 * system whose visible area is [-100, 100] x [-100, 100], faces upwards (angle 0, turning
 * clockwise) and has a black pen that is down. It draws onto a 600 x 600 pixel image.
 */
public class Turtle {

    public static final int SIZE = 600;

    private final BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
    private double x, y, angle;
    private boolean down = true;
    private Color color = Color.BLACK;
    private Runnable changeListener = () -> {};

    public synchronized void setChangeListener(Runnable listener) {
        this.changeListener = listener == null ? () -> {} : listener;
    }

    /** Places the turtle; the color becomes black. The drawing is kept. */
    public synchronized void reset(double x, double y, double degrees, boolean down) {
        this.x = x;
        this.y = y;
        this.angle = degrees;
        this.down = down;
        this.color = Color.BLACK;
    }

    public synchronized void move(double distance) {
        double a = Math.toRadians(angle);
        double nx = x + distance * Math.sin(a);
        double ny = y + distance * Math.cos(a);
        if (down) {
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(color);
            g.setStroke(new BasicStroke(1));
            g.draw(new Line2D.Double(300 + 3 * x, 300 - 3 * y, 300 + 3 * nx, 300 - 3 * ny));
            g.dispose();
            changeListener.run();
        }
        x = nx;
        y = ny;
    }

    public synchronized void turn(double degrees) {
        angle = (angle + degrees) % 360.0;
    }

    public synchronized void color(double red, double green, double blue) {
        color = Surface.color(red, green, blue, 1);
    }

    public synchronized void pen(boolean down) {
        this.down = down;
    }

    public synchronized BufferedImage snapshot() {
        BufferedImage copy = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }
}
