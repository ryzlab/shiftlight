// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

/** Simulator view: the LEDs as they light up at the current RPM. */
public class LedPreview extends JComponent {
    private final AppModel model;
    private Color[] colors = new Color[0];

    public LedPreview(AppModel model) {
        this.model = model;
        setPreferredSize(new Dimension(420, 160));
        setOpaque(true);
    }

    public void setColors(Color[] colors) {
        this.colors = colors;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        LedPainter.antialias(g);
        g.setColor(new Color(16, 16, 18));
        g.fillRect(0, 0, getWidth(), getHeight());
        Rectangle area = new Rectangle(16, 16, getWidth() - 32, getHeight() - 32);
        LedPainter.Fit fit = LedPainter.fit(model.project().leds, area, 2.5);
        LedPainter.paintLit(g, model.project().leds, colors, fit, true);
        g.dispose();
    }
}
