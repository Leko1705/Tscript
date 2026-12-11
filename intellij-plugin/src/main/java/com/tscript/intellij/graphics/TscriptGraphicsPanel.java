package com.tscript.intellij.graphics;

import com.intellij.openapi.Disposable;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTabbedPane;
import com.intellij.util.ui.JBUI;
import com.tscript.runtime.view.KeyNames;
import com.tscript.runtime.view.View;
import com.tscript.runtime.view.ViewProtocol;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;

/** The content of the "Tscript Graphics" tool window: a tab for the canvas and one for the turtle. */
public final class TscriptGraphicsPanel extends JPanel {

    private final TscriptGraphicsService service;
    private final JBTabbedPane tabs = new JBTabbedPane();
    private final CanvasView canvas = new CanvasView();
    private final TurtleView turtle = new TurtleView();
    private final JBLabel status = new JBLabel();
    private View shown;

    public TscriptGraphicsPanel(@NotNull TscriptGraphicsService service, @NotNull Disposable parent) {
        super(new BorderLayout());
        this.service = service;
        tabs.addTab("Canvas", canvas);
        tabs.addTab("Turtle", turtle);
        add(tabs, BorderLayout.CENTER);
        status.setBorder(JBUI.Borders.empty(2, 6));
        add(status, BorderLayout.SOUTH);
        service.setCanvasComponent(canvas);
        com.intellij.openapi.util.Disposer.register(parent, () -> service.setCanvasComponent(null));
        service.addListener(this::update, parent);
        update();
    }

    /** The canvas, which receives the keyboard events for the program. */
    @NotNull JComponent getCanvas() {
        return canvas;
    }

    private void update() {
        status.setText(service.getStatus());
        View view = service.getShownView();
        if (view != shown) {
            shown = view;
            tabs.setSelectedIndex(view == View.CANVAS ? 0 : 1);
        }
        canvas.repaint();
        turtle.repaint();
    }

    private final class CanvasView extends JPanel {

        CanvasView() {
            setBackground(Color.WHITE);
            setFocusable(true);
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    if (getWidth() > 0 && getHeight() > 0) service.sendResize(getWidth(), getHeight());
                }
            });
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    service.sendMouse(ViewProtocol.MOUSE_MOVE, e.getX(), e.getY(), KeyNames.button(e), KeyNames.buttons(e), KeyNames.modifiers(e));
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    mouseMoved(e);
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    service.sendMouse(ViewProtocol.MOUSE_DOWN, e.getX(), e.getY(), KeyNames.button(e), KeyNames.buttons(e), KeyNames.modifiers(e));
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    service.sendMouse(ViewProtocol.MOUSE_UP, e.getX(), e.getY(), KeyNames.button(e), KeyNames.buttons(e), KeyNames.modifiers(e));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    service.sendMouse(ViewProtocol.MOUSE_OUT, e.getX(), e.getY(), 0, 0, 0);
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    service.sendKey(ViewProtocol.KEY_DOWN, KeyNames.keyName(e), KeyNames.modifiers(e));
                }

                @Override
                public void keyReleased(KeyEvent e) {
                    service.sendKey(ViewProtocol.KEY_UP, KeyNames.keyName(e), KeyNames.modifiers(e));
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage image = service.getImage(View.CANVAS);
            if (image != null) g.drawImage(image, 0, 0, null);
        }
    }

    private final class TurtleView extends JPanel {

        TurtleView() {
            setBackground(Color.WHITE);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage image = service.getImage(View.TURTLE);
            if (image == null) return;
            // the turtle area is square and centered
            int size = Math.min(getWidth(), getHeight());
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(image, (getWidth() - size) / 2, (getHeight() - size) / 2, size, size, null);
        }
    }
}
