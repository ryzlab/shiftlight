// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Draws the application icon (a tachometer ringed by shift light LEDs) and writes it in the
 * formats jpackage and the app need. Run from the java/ directory:
 *
 * <pre>java packaging/icon/IconGenerator.java</pre>
 *
 * Writes packaging/icon/shiftlight.{icns,ico,png} and src/main/resources/icons/icon-N.png.
 */
public class IconGenerator {
    private static final double C = 512;          // canvas center, in 1024 units
    private static final double CY = 545;         // gauge center
    private static final int LEDS = 11;
    private static final double SWEEP_START = 225; // degrees, 0 = 3 o'clock, counter-clockwise
    private static final double SWEEP = 270;

    public static void main(String[] args) throws IOException {
        Path packaging = Path.of("packaging/icon");
        Path resources = Path.of("src/main/resources/icons");
        Files.createDirectories(packaging);
        Files.createDirectories(resources);

        // Window/taskbar icons used at runtime.
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            ImageIO.write(render(size), "png", resources.resolve("icon-" + size + ".png").toFile());
        }
        // Linux (jpackage wants a PNG).
        ImageIO.write(render(512), "png", packaging.resolve("shiftlight.png").toFile());
        Files.write(packaging.resolve("shiftlight.ico"), ico(16, 24, 32, 48, 64, 128, 256));
        Files.write(packaging.resolve("shiftlight.icns"), icns());
        System.out.println("Icons written to " + packaging.toAbsolutePath() + " and " + resources.toAbsolutePath());
    }

    /** Renders the icon at the given pixel size; all drawing is in 1024x1024 units. */
    static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(size / 1024.0, size / 1024.0);
        boolean small = size <= 32;

        // Body: rounded square following the macOS icon grid (824 px content, 100 px margin).
        Shape body = new RoundRectangle2D.Double(100, 100, 824, 824, 370, 370);
        g.setPaint(new GradientPaint(0, 100, new Color(0x3A3E47), 0, 924, new Color(0x0E0F12)));
        g.fill(body);
        g.setClip(body);
        g.setPaint(new RadialGradientPaint((float) C, (float) CY, 420f, new float[]{0f, 1f},
                new Color[]{new Color(0x1C1F25), new Color(0x1C1F25, true)}));
        g.fill(new Ellipse2D.Double(C - 420, CY - 420, 840, 840));

        // Bezel ring.
        g.setStroke(new BasicStroke(small ? 22 : 14));
        g.setPaint(new GradientPaint(0, 150, new Color(0x6A707C), 0, 900, new Color(0x1A1C21)));
        g.draw(new Ellipse2D.Double(C - 380, CY - 380, 760, 760));

        // Tick marks: major at every LED, red from 8k.
        if (!small) {
            for (int k = 0; k <= 20; k++) {
                double v = k / 20.0;
                boolean major = k % 2 == 0;
                boolean red = v >= 0.8;
                g.setStroke(new BasicStroke(major ? 14 : 8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(red ? new Color(0xFF3B30) : new Color(0xC9CED6));
                line(g, v, major ? 205 : 225, 262);
            }
        }

        // Shift light LEDs around the dial.
        for (int i = 0; i < LEDS; i++) {
            double v = i / (double) (LEDS - 1);
            Color c = i < 4 ? new Color(0x22E06B) : i < 8 ? new Color(0xFFB21E) : new Color(0xFF2D2D);
            double a = Math.toRadians(SWEEP_START - SWEEP * v);
            double x = C + 322 * Math.cos(a);
            double y = CY - 322 * Math.sin(a);
            double r = small ? 44 : 36;
            double glow = r * 2.6;
            g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) glow, new float[]{0f, 1f},
                    new Color[]{alpha(c, 150), alpha(c, 0)}));
            g.fill(new Ellipse2D.Double(x - glow, y - glow, glow * 2, glow * 2));
            g.setPaint(new RadialGradientPaint((float) (x - r * 0.3), (float) (y - r * 0.35), (float) (r * 1.25),
                    new float[]{0f, 0.45f, 1f}, new Color[]{Color.WHITE, c, c.darker()}));
            g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        }

        // "RPM" label.
        if (!small) {
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 78));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(0xAEB4BE));
            g.drawString("RPM", (float) (C - fm.stringWidth("RPM") / 2.0), (float) (CY + 230));
        }

        // Needle pointing into the red zone, with a glow.
        double v = 0.86;
        double a = Math.toRadians(SWEEP_START - SWEEP * v);
        double len = small ? 300 : 285;
        double ux = Math.cos(a), uy = -Math.sin(a);   // along the needle
        double px = -uy, py = ux;                      // perpendicular
        double base = small ? 30 : 22;
        Path2D.Double needle = new Path2D.Double();
        needle.moveTo(C - ux * 70 + px * base * 0.8, CY - uy * 70 + py * base * 0.8);
        needle.lineTo(C + ux * len + px * 5, CY + uy * len + py * 5);
        needle.lineTo(C + ux * len - px * 5, CY + uy * len - py * 5);
        needle.lineTo(C - ux * 70 - px * base * 0.8, CY - uy * 70 - py * base * 0.8);
        needle.closePath();
        for (int i = 4; i >= 1; i--) {
            g.setStroke(new BasicStroke(i * 14, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 70, 40, 22));
            g.draw(needle);
        }
        g.setPaint(new GradientPaint((float) C, (float) CY, new Color(0xFF7A45),
                (float) (C + ux * len), (float) (CY + uy * len), new Color(0xFF2A1F)));
        g.fill(needle);

        // Hub.
        double hub = small ? 62 : 50;
        g.setPaint(new RadialGradientPaint((float) (C - 15), (float) (CY - 18), (float) (hub * 1.4), new float[]{0f, 1f},
                new Color[]{new Color(0x9AA1AD), new Color(0x22252B)}));
        g.fill(new Ellipse2D.Double(C - hub, CY - hub, hub * 2, hub * 2));
        g.setColor(new Color(0xFF3B30));
        g.fill(new Ellipse2D.Double(C - hub * 0.32, CY - hub * 0.32, hub * 0.64, hub * 0.64));

        // Glass highlight across the top.
        g.setPaint(new GradientPaint(0, 100, new Color(255, 255, 255, 34), 0, 470, new Color(255, 255, 255, 0)));
        g.fill(new java.awt.geom.Rectangle2D.Double(100, 100, 824, 370));

        g.setClip(null);
        g.setStroke(new BasicStroke(4));
        g.setColor(new Color(255, 255, 255, 40));
        g.draw(body);
        g.dispose();
        return img;
    }

    private static void line(Graphics2D g, double v, double r0, double r1) {
        double a = Math.toRadians(SWEEP_START - SWEEP * v);
        double cos = Math.cos(a), sin = Math.sin(a);
        g.draw(new java.awt.geom.Line2D.Double(C + r0 * cos, CY - r0 * sin, C + r1 * cos, CY - r1 * sin));
    }

    private static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    private static byte[] png(int size) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(render(size), "png", out);
        return out.toByteArray();
    }

    /** Windows .ico with PNG-compressed entries. */
    static byte[] ico(int... sizes) throws IOException {
        byte[][] images = new byte[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            images[i] = png(sizes[i]);
        }
        int offset = 6 + 16 * sizes.length;
        ByteBuffer header = ByteBuffer.allocate(offset).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i] >= 256 ? 0 : sizes[i];
            header.put((byte) s).put((byte) s).put((byte) 0).put((byte) 0);
            header.putShort((short) 1).putShort((short) 32);
            header.putInt(images[i].length).putInt(offset);
            offset += images[i].length;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(header.array());
        for (byte[] image : images) {
            out.write(image);
        }
        return out.toByteArray();
    }

    /** macOS .icns with PNG entries. */
    static byte[] icns() throws IOException {
        Map<String, Integer> types = new LinkedHashMap<>();
        types.put("icp4", 16);
        types.put("icp5", 32);
        types.put("ic11", 32);   // 16@2x
        types.put("icp6", 64);
        types.put("ic12", 64);   // 32@2x
        types.put("ic07", 128);
        types.put("ic08", 256);
        types.put("ic13", 256);  // 128@2x
        types.put("ic09", 512);
        types.put("ic14", 512);  // 256@2x
        types.put("ic10", 1024); // 512@2x
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(body);
        for (Map.Entry<String, Integer> e : types.entrySet()) {
            byte[] data = png(e.getValue());
            d.writeBytes(e.getKey());
            d.writeInt(8 + data.length);
            d.write(data);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(out);
        o.writeBytes("icns");
        o.writeInt(8 + body.size());
        o.write(body.toByteArray());
        return out.toByteArray();
    }
}
