package com.tscript.runtime.view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/**
 * A drawing target of the canvas functions: the canvas itself or a {@code canvas.Bitmap}.
 * As in the reference implementation (an HTML canvas), every surface has its own drawing
 * state (colors, line width, font, text alignment, transformation and opacity). The
 * default line and fill colors are black, the default font is a 16px Helvetica font.
 * <p>
 * All methods are thread safe: displays read the image while the program draws.
 */
public class Surface {

    private BufferedImage image;
    private Color lineColor = Color.BLACK;
    private Color fillColor = Color.BLACK;
    private double lineWidth = 1;
    private Font font = defaultFont(16);
    private String fontFace = "Helvetica";
    private String textAlign = "left";
    private AffineTransform transform = new AffineTransform();
    private double opacity = 1;
    private Runnable changeListener = () -> {};

    public Surface(int width, int height) {
        this.image = new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
    }

    public Surface(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        this.image = copy;
    }

    private static Font defaultFont(int size) {
        return new Font("Helvetica", Font.PLAIN, size);
    }

    public synchronized void setChangeListener(Runnable listener) {
        this.changeListener = listener == null ? () -> {} : listener;
    }

    private void changed() {
        changeListener.run();
    }

    public synchronized int width() {
        return image.getWidth();
    }

    public synchronized int height() {
        return image.getHeight();
    }

    /** Copies the current content (for displays). */
    public synchronized BufferedImage snapshot() {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        if (image.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferInt source
                && copy.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferInt target
                && source.getData().length == target.getData().length) {
            // the pixels are copied as a whole (fast: the canvas is copied after every event in event mode)
            System.arraycopy(source.getData(), 0, target.getData(), 0, target.getData().length);
            return copy;
        }
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    /** The image itself; callers must synchronize on this surface. */
    synchronized BufferedImage image() {
        return image;
    }

    /** Changes the size (of the canvas, when its window is resized); the content is kept. */
    public synchronized void resize(int width, int height) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (width == image.getWidth() && height == image.getHeight()) return;
        BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = resized.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        image = resized;
        changed();
    }

    /* ---------------- properties ---------------- */

    public synchronized void setLineWidth(double width) {
        lineWidth = width;
    }

    public synchronized void setLineColor(double r, double g, double b, double a) {
        lineColor = color(r, g, b, a);
    }

    public synchronized void setFillColor(double r, double g, double b, double a) {
        fillColor = color(r, g, b, a);
    }

    public synchronized void setOpacity(double alpha) {
        opacity = clip(alpha);
    }

    public synchronized void setFont(String face, double size) {
        fontFace = face;
        font = new Font(face, Font.PLAIN, 1).deriveFont((float) size);
    }

    public synchronized void setTextAlign(String alignment) {
        textAlign = alignment;
    }

    static Color color(double r, double g, double b, double a) {
        return new Color((float) clip(r), (float) clip(g), (float) clip(b), (float) clip(a));
    }

    private static double clip(double value) {
        if (Double.isNaN(value)) return 0;
        return Math.max(0, Math.min(1, value));
    }

    /* ---------------- transformations ---------------- */

    public synchronized void reset() {
        transform = new AffineTransform();
    }

    public synchronized void shift(double dx, double dy) {
        transform.translate(dx, dy);
    }

    public synchronized void scale(double factor) {
        transform.scale(factor, factor);
    }

    public synchronized void rotate(double angle) {
        transform.rotate(angle);
    }

    /** Transforms coordinates (x, y) into A (x, y) + b. */
    public synchronized void transform(double a11, double a12, double a21, double a22, double b1, double b2) {
        transform.concatenate(new AffineTransform(a11, a21, a12, a22, b1, b2));
    }

    /* ---------------- drawing ---------------- */

    private Graphics2D graphics() {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setTransform(transform);
        if (opacity < 1) g.setComposite(AlphaComposite.SrcOver.derive((float) opacity));
        g.setStroke(new BasicStroke((float) lineWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.setFont(font);
        return g;
    }

    private void stroke(Shape shape) {
        Graphics2D g = graphics();
        g.setColor(lineColor);
        g.draw(shape);
        g.dispose();
    }

    private void fill(Shape shape) {
        Graphics2D g = graphics();
        g.setColor(fillColor);
        g.fill(shape);
        g.dispose();
    }

    /** Fills the whole surface with the fill color and resets the transformation. */
    public synchronized void clear() {
        transform = new AffineTransform();
        Graphics2D g = image.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.setColor(fillColor);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.dispose();
        changed();
    }

    public synchronized void line(double x1, double y1, double x2, double y2) {
        stroke(new Line2D.Double(x1, y1, x2, y2));
        changed();
    }

    public synchronized void rect(double left, double top, double width, double height) {
        stroke(new Rectangle2D.Double(left, top, width, height));
        changed();
    }

    public synchronized void fillRect(double left, double top, double width, double height) {
        fill(new Rectangle2D.Double(left, top, width, height));
        changed();
    }

    public synchronized void frameRect(double left, double top, double width, double height) {
        Shape shape = new Rectangle2D.Double(left, top, width, height);
        fill(shape);
        stroke(shape);
        changed();
    }

    private static Shape circleShape(double x, double y, double radius) {
        return new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius);
    }

    public synchronized void circle(double x, double y, double radius) {
        stroke(circleShape(x, y, radius));
        changed();
    }

    public synchronized void fillCircle(double x, double y, double radius) {
        fill(circleShape(x, y, radius));
        changed();
    }

    public synchronized void frameCircle(double x, double y, double radius) {
        Shape shape = circleShape(x, y, radius);
        fill(shape);
        stroke(shape);
        changed();
    }

    private static Path2D polygon(double[][] points, boolean closed) {
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i < points.length; i++) {
            if (i == 0) path.moveTo(points[i][0], points[i][1]);
            else path.lineTo(points[i][0], points[i][1]);
        }
        if (closed && points.length > 0) path.closePath();
        return path;
    }

    public synchronized void curve(double[][] points, boolean closed) {
        stroke(polygon(points, closed));
        changed();
    }

    public synchronized void fillArea(double[][] points) {
        fill(polygon(points, true));
        changed();
    }

    public synchronized void frameArea(double[][] points) {
        Shape shape = polygon(points, true);
        fill(shape);
        stroke(shape);
        changed();
    }

    /** Draws text with the fill color; (x, y) is the top of the text, aligned as set by setTextAlign. */
    public synchronized void text(double x, double y, String str) {
        Graphics2D g = graphics();
        g.setColor(fillColor);
        FontMetrics metrics = g.getFontMetrics();
        double width = metrics.getStringBounds(str, g).getWidth();
        double left = switch (textAlign) {
            case "center" -> x - width / 2;
            case "right" -> x - width;
            default -> x;
        };
        g.drawString(str, (float) left, (float) (y + metrics.getAscent()));
        g.dispose();
        changed();
    }

    /** The raw RGBA value of a pixel (not transformed), or null outside of the surface. */
    public synchronized int[] getPixel(int x, int y) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) return null;
        int argb = image.getRGB(x, y);
        return new int[]{(argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF};
    }

    public synchronized void setPixel(int x, int y, int r, int g, int b, int a) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) return;
        image.setRGB(x, y, ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF));
        changed();
    }

    /** Draws the image of the source surface (or a copy of this surface if source is this) at (x, y). */
    public void paintImage(double x, double y, Surface source) {
        BufferedImage content = source.snapshot();
        synchronized (this) {
            Graphics2D g = graphics();
            g.drawImage(content, AffineTransform.getTranslateInstance(x, y), null);
            g.dispose();
            changed();
        }
    }

    /** Draws the section (sx, sy, sw, sh) of the source into the rectangle (dx, dy, dw, dh). */
    public void paintImageSection(double dx, double dy, double dw, double dh, Surface source,
                                  double sx, double sy, double sw, double sh) {
        BufferedImage content = source.snapshot();
        synchronized (this) {
            Graphics2D g = graphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(content,
                    (int) Math.round(dx), (int) Math.round(dy), (int) Math.round(dx + dw), (int) Math.round(dy + dh),
                    (int) Math.round(sx), (int) Math.round(sy), (int) Math.round(sx + sw), (int) Math.round(sy + sh), null);
            g.dispose();
            changed();
        }
    }
}
