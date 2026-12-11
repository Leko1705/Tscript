package com.tscript.runtime.view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;

/**
 * Shows the canvas and the turtle in a window with one tab per view. Closing the window
 * ends the program.
 */
final class WindowDisplay implements Display {

    private static final Set<WindowDisplay> open = new HashSet<>();

    private final GraphicsContext context;
    private JFrame frame;
    private JTabbedPane tabs;
    private CanvasPanel canvasPanel;
    private TurtlePanel turtlePanel;

    WindowDisplay(GraphicsContext context) throws Exception {
        this.context = context;
        SwingUtilities.invokeAndWait(this::create);
        synchronized (open) {
            open.add(this);
        }
    }

    private void create() {
        frame = new JFrame("Tscript");
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        tabs = new JTabbedPane();
        canvasPanel = new CanvasPanel();
        turtlePanel = new TurtlePanel();
        tabs.addTab("Canvas", canvasPanel);
        tabs.addTab("Turtle", turtlePanel);
        frame.getContentPane().add(tabs);
        canvasPanel.setPreferredSize(new Dimension(GraphicsContext.DEFAULT_WIDTH, GraphicsContext.DEFAULT_HEIGHT));
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                synchronized (open) {
                    open.remove(WindowDisplay.this);
                    open.notifyAll();
                }
                // closing the window ends a running program
                context.vm().exit(0);
            }
        });
        frame.setVisible(true);
        canvasPanel.requestFocusInWindow();
    }

    @Override
    public void show(View view) {
        SwingUtilities.invokeLater(() -> {
            tabs.setSelectedIndex(view == View.CANVAS ? 0 : 1);
            if (view == View.CANVAS) canvasPanel.requestFocusInWindow();
        });
    }

    @Override
    public void changed(View view) {
        if (view == View.CANVAS) canvasPanel.repaint();
        else turtlePanel.repaint();
    }

    @Override
    public void programEnded() {
        SwingUtilities.invokeLater(() -> frame.setTitle("Tscript (finished)"));
    }

    static void awaitAllClosed() {
        synchronized (open) {
            while (!open.isEmpty()) {
                try {
                    open.wait();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private final class CanvasPanel extends JPanel {

        CanvasPanel() {
            setBackground(Color.WHITE);
            setFocusable(true);
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    if (getWidth() > 0 && getHeight() > 0) context.canvasResized(getWidth(), getHeight());
                }
            });
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    context.events().enqueue("canvas.mousemove",
                            EventObjects.mouseMove(e.getX(), e.getY(), KeyNames.buttons(e), KeyNames.modifiers(e)));
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    mouseMoved(e);
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    context.events().enqueue("canvas.mousedown", EventObjects.mouseButton(e.getX(), e.getY(),
                            KeyNames.button(e), KeyNames.buttons(e), KeyNames.modifiers(e)));
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    context.events().enqueue("canvas.mouseup", EventObjects.mouseButton(e.getX(), e.getY(),
                            KeyNames.button(e), KeyNames.buttons(e), KeyNames.modifiers(e)));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    context.events().enqueue("canvas.mouseout", null);
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    context.events().enqueue("canvas.keydown", EventObjects.keyboard(KeyNames.keyName(e), KeyNames.modifiers(e)));
                }

                @Override
                public void keyReleased(KeyEvent e) {
                    context.events().enqueue("canvas.keyup", EventObjects.keyboard(KeyNames.keyName(e), KeyNames.modifiers(e)));
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage frame = context.presentedCanvas();
            if (frame != null) {
                g.drawImage(frame, 0, 0, null);
                return;
            }
            Surface canvas = context.canvasSurface();
            synchronized (canvas) {
                g.drawImage(canvas.image(), 0, 0, null);
            }
        }
    }

    private final class TurtlePanel extends JPanel {

        TurtlePanel() {
            setBackground(Color.WHITE);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage image = context.turtleSurface().snapshot();
            int size = Math.min(getWidth(), getHeight());
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(image, (getWidth() - size) / 2, (getHeight() - size) / 2, size, size, null);
        }
    }
}
