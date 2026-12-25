// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * The effect rows. Each row shows its LEDs and settings with buttons on the left, and its RPM
 * range as a bar on a 0–9999 RPM axis on the right. Like clips in a video editor, a bar can be
 * dragged to move the range, or by its ends to change start or end RPM. Click or drag in the
 * ruler to set the simulator RPM.
 */
public class TimelinePanel extends JPanel {
    static final int INFO_WIDTH = 420;
    static final int ROW_HEIGHT = 58;
    static final int INSET = 12;
    private static final int HANDLE = 6;
    private static final Color LANE_BG = new Color(36, 36, 40);
    private static final Color GRID = new Color(58, 58, 64);
    private static final Color CURSOR = new Color(255, 70, 70);

    private final AppModel model;
    private final RowsPanel rows = new RowsPanel();
    private final List<EffectRow> rowList = new ArrayList<>();
    private final Ruler ruler = new Ruler();

    public TimelinePanel(AppModel model) {
        super(new BorderLayout());
        this.model = model;
        setBorder(BorderFactory.createTitledBorder(title()));
        JScrollPane scroll = new JScrollPane(rows);
        scroll.setColumnHeaderView(ruler);
        scroll.getVerticalScrollBar().setUnitIncrement(ROW_HEIGHT / 2);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        add(scroll, BorderLayout.CENTER);
        rows.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                model.selectEffect(null);
            }
        });

        model.addListener(new AppModel.Listener() {
            @Override
            public void projectChanged(boolean structural) {
                if (structural) {
                    rebuild();
                } else {
                    rowList.forEach(EffectRow::refresh);
                }
            }

            @Override
            public void effectSelectionChanged() {
                rowList.forEach(EffectRow::refresh);
                Effect sel = model.selectedEffect();
                for (EffectRow row : rowList) {
                    if (row.effect == sel) {
                        rows.scrollRectToVisible(row.getBounds());
                    }
                }
            }

            @Override
            public void positionChanged() {
                ruler.repaint();
                rowList.forEach(r -> r.lane.repaint());
            }

            @Override
            public void axisChanged() {
                ((javax.swing.border.TitledBorder) getBorder()).setTitle(title());
                repaint();
                ruler.repaint();
                rowList.forEach(r -> r.lane.repaint());
            }
        });
        rebuild();
    }

    private void rebuild() {
        rows.removeAll();
        rowList.clear();
        List<Effect> effects = model.effects();
        for (int i = 0; i < effects.size(); i++) {
            EffectRow row = new EffectRow(effects.get(i), i);
            rowList.add(row);
            rows.add(row);
        }
        if (effects.isEmpty()) {
            JLabel hint = new JLabel(model.isWelcome() && model.project().welcomeDurationMs == 0
                    ? "Set a duration above to create a welcome pattern."
                    : "No effects yet. Select LEDs in the layout, choose the settings and press \"Add effect\".");
            hint.setForeground(Color.GRAY);
            hint.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
            hint.setAlignmentX(LEFT_ALIGNMENT);
            rows.add(hint);
        }
        rows.add(Box.createVerticalGlue());
        rows.revalidate();
        rows.repaint();
    }

    private String title() {
        return model.isWelcome()
                ? "Welcome pattern – played once at power on; lower rows override upper rows"
                : "Effects – evaluated top to bottom, lower rows override upper rows";
    }

    /** Axis value (RPM, or ms for the welcome pattern) to x within a lane of the given width. */
    int rpmToX(int rpm, int width) {
        return INSET + (int) Math.round(rpm * (double) (width - 2 * INSET) / model.axisMax());
    }

    int xToRpm(int x, int width) {
        int rpm = (int) Math.round((x - INSET) * (double) model.axisMax() / (width - 2 * INSET));
        return Math.max(0, Math.min(model.axisMax(), rpm));
    }

    /** Light grid lines; dark ones every 1000 (RPM or ms). */
    private int gridStep() {
        return model.isWelcome() && model.axisMax() <= 2000 ? 100 : 500;
    }

    void paintGrid(Graphics2D g, int width, int height) {
        for (int v = 0; v <= model.axisMax(); v += gridStep()) {
            int x = rpmToX(v, width);
            g.setColor(v % 1000 == 0 ? GRID : new Color(46, 46, 52));
            g.drawLine(x, 0, x, height);
        }
    }

    /** Rows container that follows the viewport width so lanes line up with the ruler. */
    private static class RowsPanel extends JPanel implements Scrollable {
        RowsPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(INFO_WIDTH + 600, ROW_HEIGHT * 4);
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return ROW_HEIGHT / 2;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    /** RPM axis above the lanes; click or drag to set the simulator RPM. */
    private class Ruler extends JComponent {
        Ruler() {
            setPreferredSize(new Dimension(INFO_WIDTH + 600, 26));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Click or drag to set the simulator RPM");
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    set(e);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    set(e);
                }

                private void set(MouseEvent e) {
                    if (e.getX() >= INFO_WIDTH) {
                        model.setPosition(xToRpm(e.getX() - INFO_WIDTH, getWidth() - INFO_WIDTH));
                    }
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            LedPainter.antialias(g);
            g.setColor(UIManager.getColor("Panel.background"));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(UIManager.getColor("Label.foreground"));
            g.setFont(getFont().deriveFont(Font.BOLD, 11f));
            g.drawString(model.format(model.position()), 8, 17);

            int w = getWidth() - INFO_WIDTH;
            g.translate(INFO_WIDTH, 0);
            g.setColor(LANE_BG);
            g.fillRect(0, 0, w, getHeight());
            g.setFont(getFont().deriveFont(10f));
            boolean welcome = model.isWelcome();
            int minor = welcome ? 100 : 250;
            // Short welcome patterns get a label every half second.
            int labelStep = welcome && model.axisMax() <= 2000 ? 500 : 1000;
            for (int v = 0; v <= model.axisMax(); v += minor) {
                int x = rpmToX(v, w);
                boolean major = v % 1000 == 0;
                g.setColor(major ? Color.LIGHT_GRAY : Color.GRAY);
                g.drawLine(x, getHeight() - (major ? 10 : v % 500 == 0 ? 6 : 3), x, getHeight());
                if (v % labelStep == 0) {
                    String s = welcome ? AppModel.secondsShort(v) + " s" : v == 0 ? "0" : (v / 1000) + "k";
                    int sx = Math.min(x - g.getFontMetrics().stringWidth(s) / 2, w - g.getFontMetrics().stringWidth(s) - 2);
                    g.drawString(s, sx, 11);
                }
            }
            int cx = rpmToX(model.position(), w);
            g.setColor(CURSOR);
            g.fillPolygon(new int[]{cx - 5, cx + 5, cx}, new int[]{getHeight() - 8, getHeight() - 8, getHeight()}, 3);
            g.dispose();
        }
    }

    /** One effect: info and buttons on the left, RPM range bar on the right. */
    private class EffectRow extends JPanel {
        final Effect effect;
        final int index;
        final Lane lane;
        private final JLabel title = new JLabel();
        private final JLabel details = new JLabel();

        EffectRow(Effect effect, int index) {
            super(new BorderLayout());
            this.effect = effect;
            this.index = index;
            this.lane = new Lane(this);
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, ROW_HEIGHT));
            setPreferredSize(new Dimension(INFO_WIDTH + 600, ROW_HEIGHT));

            JPanel info = new JPanel(new BorderLayout(6, 0));
            info.setPreferredSize(new Dimension(INFO_WIDTH, ROW_HEIGHT));
            info.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 4));
            info.setOpaque(false);

            JLabel number = new JLabel(String.valueOf(index + 1), SwingConstants.CENTER);
            number.setPreferredSize(new Dimension(22, 10));
            number.setFont(number.getFont().deriveFont(Font.BOLD));
            JPanel west = new JPanel(new BorderLayout(4, 0));
            west.setOpaque(false);
            west.add(number, BorderLayout.WEST);
            west.add(new LedThumbnail(), BorderLayout.CENTER);
            info.add(west, BorderLayout.WEST);

            JPanel text = new JPanel(new GridLayout(2, 1));
            text.setOpaque(false);
            details.setFont(details.getFont().deriveFont(11f));
            text.add(title);
            text.add(details);
            info.add(text, BorderLayout.CENTER);

            JPanel buttons = new JPanel(new GridLayout(2, 2, 2, 2));
            buttons.setOpaque(false);
            buttons.add(smallButton("▲", "Move up (evaluated earlier)", () -> move(-1)));
            buttons.add(smallButton("Clone", "Add a copy of this effect below it", this::cloneEffect));
            buttons.add(smallButton("▼", "Move down (evaluated later, overrides rows above)", () -> move(1)));
            buttons.add(smallButton("Delete", "Delete this effect", this::delete));
            JPanel buttonWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
            buttonWrap.setOpaque(false);
            buttonWrap.add(buttons);
            info.add(buttonWrap, BorderLayout.EAST);

            add(info, BorderLayout.WEST);
            add(lane, BorderLayout.CENTER);
            setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, GRID));

            MouseAdapter select = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    model.selectEffect(effect);
                }
            };
            addMouseListener(select);
            info.addMouseListener(select);
            refresh();
        }

        private JButton smallButton(String text, String tip, Runnable action) {
            JButton b = new JButton(text);
            b.setMargin(new Insets(0, 4, 0, 4));
            b.setFont(b.getFont().deriveFont(10f));
            b.setFocusable(false);
            b.setToolTipText(tip);
            b.addActionListener(e -> action.run());
            return b;
        }

        void refresh() {
            boolean selected = model.selectedEffect() == effect;
            Color bg = UIManager.getColor("Panel.background");
            setBackground(selected ? LedPainter.mix(bg, new Color(70, 120, 200), 0.45) : bg);
            title.setText("<html><b>" + model.formatRange(effect.startRpm, effect.endRpm) + "</b> · " + effect.pattern + "</html>");
            String colors = ProjectIO.toHex(effect.startColor, "#") + " → " + ProjectIO.toHex(effect.endColor, "#");
            String interval = effect.pattern.hasInterval() ? " · " + effect.startInterval + "→" + effect.endInterval + " ms" : "";
            details.setText("LEDs " + Effect.describeLeds(effect.leds) + " · " + colors + interval);
            details.setToolTipText(details.getText());
            repaint();
        }

        private void move(int delta) {
            List<Effect> list = model.effects();
            int to = index + delta;
            if (to < 0 || to >= list.size()) {
                return;
            }
            list.remove(index);
            list.add(to, effect);
            model.fireProjectChanged(true);
        }

        private void cloneEffect() {
            if (model.project().allEffects().size() >= ArduinoLink.MAX_EFFECTS) {
                return;
            }
            Effect copy = effect.copy();
            model.effects().add(index + 1, copy);
            model.fireProjectChanged(true);
            model.selectEffect(copy);
        }

        private void delete() {
            model.effects().remove(effect);
            model.fireProjectChanged(true);
        }

        /** Small map of the layout with this effect's LEDs highlighted. */
        private class LedThumbnail extends JComponent {
            LedThumbnail() {
                setPreferredSize(new Dimension(84, ROW_HEIGHT - 8));
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                LedPainter.antialias(g);
                g.setColor(new Color(24, 24, 26));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                LedPainter.Fit fit = LedPainter.fit(model.project().leds, new Rectangle(3, 3, getWidth() - 6, getHeight() - 6), 1);
                Color mid = LedPainter.mix(effect.startColor, effect.endColor, 0.5);
                LedPainter.paintSelection(g, model.project().leds, i -> effect.leds.contains(i) ? mid : null, fit);
                g.dispose();
            }
        }
    }

    /** The RPM range bar of one effect. */
    private class Lane extends JComponent {
        private enum Drag { NONE, START, END, MOVE }

        private final EffectRow row;
        private Drag drag = Drag.NONE;
        private int pressRpm;
        private int origStart;
        private int origEnd;

        Lane(EffectRow row) {
            this.row = row;
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    model.selectEffect(row.effect);
                    drag = hit(e.getX());
                    pressRpm = xToRpm(e.getX(), getWidth());
                    origStart = row.effect.startRpm;
                    origEnd = row.effect.endRpm;
                    if (drag != Drag.NONE) {
                        model.beginEdit();  // the whole drag is one undo step
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (drag == Drag.NONE) {
                        return;
                    }
                    int delta = xToRpm(e.getX(), getWidth()) - pressRpm;
                    int snap = e.isAltDown() ? model.fineStep() : model.snapStep();
                    int max = model.isWelcome() ? model.project().welcomeDurationMs : Effect.MAX_RPM;
                    Effect ef = row.effect;
                    switch (drag) {
                        case START -> ef.startRpm = clamp(snap(origStart + delta, snap), 0, ef.endRpm);
                        case END -> ef.endRpm = clamp(snap(origEnd + delta, snap), ef.startRpm, max);
                        case MOVE -> {
                            int len = origEnd - origStart;
                            int start = clamp(snap(origStart + delta, snap), 0, max - len);
                            ef.startRpm = start;
                            ef.endRpm = start + len;
                        }
                        default -> {
                        }
                    }
                    model.fireProjectChanged(false);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (drag != Drag.NONE) {
                        drag = Drag.NONE;
                        model.endEdit();
                    }
                    repaint();
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    setCursor(switch (hit(e.getX())) {
                        case START -> Cursor.getPredefinedCursor(Cursor.W_RESIZE_CURSOR);
                        case END -> Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR);
                        case MOVE -> Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR);
                        default -> Cursor.getDefaultCursor();
                    });
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            setToolTipText("Drag the bar to move the range, drag its ends to change start/end. Alt = fine steps.");
        }

        private int snap(int v, int step) {
            return Math.round(v / (float) step) * step;
        }

        private int clamp(int v, int min, int max) {
            return Math.max(min, Math.min(max, v));
        }

        private Drag hit(int x) {
            int x0 = rpmToX(row.effect.startRpm, getWidth());
            int x1 = rpmToX(row.effect.endRpm, getWidth());
            if (Math.abs(x - x1) <= HANDLE && x >= x0) {
                return Drag.END;
            }
            if (Math.abs(x - x0) <= HANDLE) {
                return Drag.START;
            }
            if (x > x0 && x < x1) {
                return Drag.MOVE;
            }
            return Drag.NONE;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            LedPainter.antialias(g);
            int w = getWidth(), h = getHeight();
            g.setColor(LANE_BG);
            g.fillRect(0, 0, w, h);
            paintGrid(g, w, h);

            Effect e = row.effect;
            boolean selected = model.selectedEffect() == e;
            int x0 = rpmToX(e.startRpm, w);
            int x1 = Math.max(x0 + 4, rpmToX(e.endRpm, w));
            RoundRectangle2D.Double bar = new RoundRectangle2D.Double(x0, 8, x1 - x0, h - 16, 8, 8);
            g.setPaint(new GradientPaint(x0, 0, e.startColor, x1, 0, e.endColor));
            g.fill(bar);
            if (e.pattern == Pattern.BLINK) {
                g.setColor(new Color(0, 0, 0, 90));
                for (int x = x0 + 6; x < x1 - 4; x += 12) {
                    g.fillRect(x, 8, 5, h - 16);
                }
            } else if (e.pattern == Pattern.FADE) {
                g.setPaint(new GradientPaint(0, 8, new Color(0, 0, 0, 0), 0, h / 2f, new Color(0, 0, 0, 110), true));
                g.fill(bar);
            }
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.setColor(selected ? Color.WHITE : new Color(0, 0, 0, 150));
            g.draw(bar);
            // Handles
            g.setColor(new Color(255, 255, 255, selected ? 220 : 120));
            g.fillRect(x0 + 2, h / 2 - 7, 2, 14);
            g.fillRect(x1 - 4, h / 2 - 7, 2, 14);

            if (drag != Drag.NONE) {
                String label = model.formatRange(e.startRpm, e.endRpm);
                g.setFont(getFont().deriveFont(Font.BOLD, 11f));
                int tw = g.getFontMetrics().stringWidth(label);
                int tx = Math.min(Math.max(2, (x0 + x1) / 2 - tw / 2), w - tw - 2);
                g.setColor(new Color(0, 0, 0, 180));
                g.fillRoundRect(tx - 4, h / 2 - 9, tw + 8, 17, 6, 6);
                g.setColor(Color.WHITE);
                g.drawString(label, tx, h / 2 + 4);
            }

            int cx = rpmToX(model.position(), w);
            g.setColor(CURSOR);
            g.setStroke(new BasicStroke(1.5f));
            g.drawLine(cx, 0, cx, h);
            g.dispose();
        }
    }
}
