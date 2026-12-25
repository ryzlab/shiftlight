// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.util.List;
import java.util.function.IntFunction;

/** Draws LEDs scaled to fit an area. Used by the simulator and the effect row thumbnails. */
public final class LedPainter {
    public static final int LED_RADIUS = 14;

    private LedPainter() {
    }

    /** Model-to-screen transform that fits all LEDs into the area, keeping aspect ratio. */
    public record Fit(double scale, double dx, double dy) {
        double x(int modelX) {
            return modelX * scale + dx;
        }

        double y(int modelY) {
            return modelY * scale + dy;
        }
    }

    public static Fit fit(List<Led> leds, Rectangle area, double maxScale) {
        if (leds.isEmpty()) {
            return new Fit(1, area.x, area.y);
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (Led led : leds) {
            minX = Math.min(minX, led.x);
            minY = Math.min(minY, led.y);
            maxX = Math.max(maxX, led.x);
            maxY = Math.max(maxY, led.y);
        }
        int r = LED_RADIUS;
        double w = maxX - minX + 2.0 * r;
        double h = maxY - minY + 2.0 * r;
        double scale = Math.min(maxScale, Math.min(area.width / w, area.height / h));
        double dx = area.x + (area.width - w * scale) / 2 - (minX - r) * scale;
        double dy = area.y + (area.height - h * scale) / 2 - (minY - r) * scale;
        return new Fit(scale, dx, dy);
    }

    public static void antialias(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /** Draws lit LEDs with a glow, as the real strip would look. */
    public static void paintLit(Graphics2D g, List<Led> leds, Color[] colors, Fit fit, boolean numbers) {
        double r = LED_RADIUS * fit.scale();
        for (int i = 0; i < leds.size(); i++) {
            Led led = leds.get(i);
            Color c = i < colors.length ? colors[i] : Color.BLACK;
            double cx = fit.x(led.x), cy = fit.y(led.y);
            int brightness = Math.max(c.getRed(), Math.max(c.getGreen(), c.getBlue()));
            if (brightness > 0) {
                float glow = (float) (r * 2.4);
                g.setPaint(new RadialGradientPaint((float) cx, (float) cy, glow, new float[]{0f, 1f},
                        new Color[]{new Color(c.getRed(), c.getGreen(), c.getBlue(), 110), new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)}));
                g.fill(new Ellipse2D.Double(cx - glow, cy - glow, glow * 2, glow * 2));
            }
            Color body = brightness > 0 ? c : new Color(45, 45, 48);
            g.setPaint(new RadialGradientPaint((float) (cx - r * 0.3), (float) (cy - r * 0.3), (float) (r * 1.3), new float[]{0f, 1f},
                    new Color[]{mix(body, Color.WHITE, brightness > 0 ? 0.55 : 0.15), body}));
            g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
            g.setColor(new Color(0, 0, 0, 120));
            g.setStroke(new BasicStroke(1f));
            g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
            if (numbers && r >= 8) {
                drawCentered(g, String.valueOf(i + 1), cx, cy, brightness > 140 ? Color.BLACK : new Color(170, 170, 170),
                        (float) Math.max(9, r * 0.8));
            }
        }
    }

    /** Draws a small map where the given LEDs are highlighted. */
    public static void paintSelection(Graphics2D g, List<Led> leds, IntFunction<Color> fill, Fit fit) {
        double r = Math.max(2, LED_RADIUS * fit.scale());
        for (int i = 0; i < leds.size(); i++) {
            Led led = leds.get(i);
            Color c = fill.apply(i);
            double cx = fit.x(led.x), cy = fit.y(led.y);
            Ellipse2D.Double shape = new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2);
            if (c != null) {
                g.setColor(c);
                g.fill(shape);
            } else {
                g.setColor(new Color(110, 110, 110));
                g.setStroke(new BasicStroke(1f));
                g.draw(shape);
            }
        }
    }

    public static void drawCentered(Graphics2D g, String text, double cx, double cy, Color color, float size) {
        Font old = g.getFont();
        g.setFont(old.deriveFont(Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(color);
        g.drawString(text, (float) (cx - fm.stringWidth(text) / 2.0), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        g.setFont(old);
    }

    public static Color mix(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
