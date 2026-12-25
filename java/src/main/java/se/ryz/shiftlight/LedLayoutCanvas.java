// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Canvas where LEDs are placed and selected.
 * <ul>
 *   <li>Click a LED to toggle it in the selection.</li>
 *   <li>Drag a LED to move it (snaps to a 10 px grid, hold Alt for free placement).</li>
 *   <li>Drag on empty space to select all LEDs in a rectangle.</li>
 *   <li>Double-click empty space to add a LED; right-click for more.</li>
 * </ul>
 */
public class LedLayoutCanvas extends JComponent {
    private static final int GRID = 10;
    private static final int R = LedPainter.LED_RADIUS;
    private static final Color SELECTED = new Color(255, 170, 0);
    private static final Color UNSELECTED = new Color(80, 80, 86);

    private final AppModel model;
    private int dragIndex = -1;
    private boolean editing;  // an LED drag is in progress: one undo step
    private Point pressPoint;
    private Point dragOffset;
    private boolean dragged;
    private Rectangle rubberBand;

    public LedLayoutCanvas(AppModel model) {
        this.model = model;
        setOpaque(true);
        ToolTipManager.sharedInstance().registerComponent(this);
        model.addListener(new AppModel.Listener() {
            @Override
            public void projectChanged(boolean structural) {
                revalidate();
                repaint();
            }

            @Override
            public void ledSelectionChanged() {
                repaint();
            }
        });
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                if (e.isPopupTrigger()) {
                    showPopup(e);
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                pressPoint = e.getPoint();
                dragged = false;
                dragIndex = ledAt(e.getPoint());
                if (dragIndex >= 0) {
                    Led led = model.project().leds.get(dragIndex);
                    dragOffset = new Point(e.getX() - led.x, e.getY() - led.y);
                    model.beginEdit();
                    editing = true;
                } else if (e.getClickCount() == 2) {
                    addLed(e.getX(), e.getY());
                    pressPoint = null;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (pressPoint == null || (!dragged && pressPoint.distance(e.getPoint()) < 4)) {
                    return;
                }
                dragged = true;
                if (dragIndex >= 0) {
                    Led led = model.project().leds.get(dragIndex);
                    int x = Math.max(R, e.getX() - dragOffset.x);
                    int y = Math.max(R, e.getY() - dragOffset.y);
                    if (!e.isAltDown()) {
                        x = Math.round(x / (float) GRID) * GRID;
                        y = Math.round(y / (float) GRID) * GRID;
                    }
                    led.x = x;
                    led.y = y;
                    model.fireProjectChanged(false);
                } else {
                    rubberBand = new Rectangle(pressPoint);
                    rubberBand.add(e.getPoint());
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showPopup(e);
                    return;
                }
                if (pressPoint != null && !dragged && dragIndex >= 0) {
                    model.toggleLed(dragIndex);
                }
                if (rubberBand != null) {
                    List<Integer> inside = new ArrayList<>(model.selectedLeds());
                    List<Led> leds = model.project().leds;
                    for (int i = 0; i < leds.size(); i++) {
                        if (rubberBand.contains(leds.get(i).x, leds.get(i).y) && !inside.contains(i)) {
                            inside.add(i);
                        }
                    }
                    rubberBand = null;
                    model.setSelectedLeds(inside);
                    repaint();
                }
                pressPoint = null;
                dragIndex = -1;
                if (editing) {
                    editing = false;
                    model.endEdit();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                setCursor(ledAt(e.getPoint()) >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = ledAt(e.getPoint());
        if (i >= 0) {
            return "LED " + (i + 1) + " – click to toggle, drag to move, right-click for more";
        }
        return "Double-click to add a LED, drag to select several";
    }

    /** Adds a LED at the given position; it gets the next number in the strip. */
    public void addLed(int x, int y) {
        List<Led> leds = model.project().leds;
        if (leds.size() >= ArduinoLink.MAX_LEDS) {
            JOptionPane.showMessageDialog(this, "The firmware supports at most " + ArduinoLink.MAX_LEDS + " LEDs.");
            return;
        }
        leds.add(new Led(Math.round(Math.max(R, x) / (float) GRID) * GRID, Math.round(Math.max(R, y) / (float) GRID) * GRID));
        model.fireProjectChanged(true);
    }

    /** Adds a LED to the right of the last one. */
    public void addLedAfterLast() {
        List<Led> leds = model.project().leds;
        if (leds.isEmpty()) {
            addLed(40, 60);
        } else {
            Led last = leds.get(leds.size() - 1);
            addLed(last.x + 40, last.y);
        }
    }

    private void showPopup(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();
        int index = ledAt(e.getPoint());
        if (index >= 0) {
            JMenuItem number = new JMenuItem("Change number of LED " + (index + 1) + "…");
            number.addActionListener(a -> changeNumber(index));
            menu.add(number);
            JMenuItem delete = new JMenuItem("Delete LED " + (index + 1));
            delete.addActionListener(a -> deleteLed(index));
            menu.add(delete);
        } else {
            JMenuItem add = new JMenuItem("Add LED here");
            add.addActionListener(a -> addLed(e.getX(), e.getY()));
            menu.add(add);
        }
        menu.show(this, e.getX(), e.getY());
    }

    private void changeNumber(int index) {
        int count = model.project().leds.size();
        String answer = JOptionPane.showInputDialog(this,
                "New number for LED " + (index + 1) + " (1–" + count + ").\nThe LED's position in the strip; LEDs in between are renumbered.",
                index + 1);
        if (answer == null) {
            return;
        }
        try {
            int to = Integer.parseInt(answer.trim()) - 1;
            if (to < 0 || to >= count) {
                throw new NumberFormatException();
            }
            if (to != index) {
                model.ledsRenumbered(model.project().moveLed(index, to));
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Enter a number between 1 and " + count + ".");
        }
    }

    private void deleteLed(int index) {
        long used = model.project().allEffects().stream().filter(ef -> ef.leds.contains(index)).count();
        if (used > 0 && JOptionPane.showConfirmDialog(this,
                "LED " + (index + 1) + " is used by " + used + " effect(s). Delete it anyway?\nHigher numbered LEDs will be renumbered.",
                "Delete LED", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        model.ledsRenumbered(model.project().removeLed(index));
    }

    private int ledAt(Point p) {
        List<Led> leds = model.project().leds;
        for (int i = leds.size() - 1; i >= 0; i--) {
            if (p.distance(leds.get(i).x, leds.get(i).y) <= R + 2) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public Dimension getPreferredSize() {
        int w = 560, h = 160;
        for (Led led : model.project().leds) {
            w = Math.max(w, led.x + R + 40);
            h = Math.max(h, led.y + R + 40);
        }
        return new Dimension(w, h);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        LedPainter.antialias(g);
        g.setColor(new Color(30, 30, 33));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(new Color(52, 52, 56));
        for (int x = 0; x < getWidth(); x += GRID * 2) {
            for (int y = 0; y < getHeight(); y += GRID * 2) {
                g.fillRect(x, y, 1, 1);
            }
        }

        List<Led> leds = model.project().leds;
        // Strip wiring order.
        if (leds.size() > 1) {
            Path2D.Double path = new Path2D.Double();
            path.moveTo(leds.get(0).x, leds.get(0).y);
            for (int i = 1; i < leds.size(); i++) {
                path.lineTo(leds.get(i).x, leds.get(i).y);
            }
            g.setColor(new Color(90, 90, 96));
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{4f, 4f}, 0f));
            g.draw(path);
        }

        for (int i = 0; i < leds.size(); i++) {
            Led led = leds.get(i);
            boolean selected = model.selectedLeds().contains(i);
            Ellipse2D.Double shape = new Ellipse2D.Double(led.x - R, led.y - R, R * 2, R * 2);
            g.setColor(selected ? SELECTED : UNSELECTED);
            g.fill(shape);
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.setColor(selected ? Color.WHITE : new Color(120, 120, 126));
            g.draw(shape);
            LedPainter.drawCentered(g, String.valueOf(i + 1), led.x, led.y, selected ? Color.BLACK : Color.WHITE, 11f);
        }

        if (rubberBand != null) {
            g.setColor(new Color(255, 170, 0, 40));
            g.fill(rubberBand);
            g.setColor(SELECTED);
            g.setStroke(new BasicStroke(1f));
            g.draw(rubberBand);
        }
        if (leds.isEmpty()) {
            LedPainter.drawCentered(g, "Double-click to add LEDs", getWidth() / 2.0, getHeight() / 2.0, Color.GRAY, 14f);
        }
        g.dispose();
    }
}
