// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;

/** A button showing a color swatch; clicking it opens a color chooser. */
public class ColorButton extends JButton {
    private Color color;

    public ColorButton(String title, Color initial) {
        this.color = initial;
        setIcon(new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                g.setColor(color);
                g.fillRect(x, y, getIconWidth(), getIconHeight());
                g.setColor(Color.GRAY);
                g.drawRect(x, y, getIconWidth() - 1, getIconHeight() - 1);
            }

            @Override
            public int getIconWidth() {
                return 36;
            }

            @Override
            public int getIconHeight() {
                return 16;
            }
        });
        updateText();
        addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, title, color);
            if (chosen != null) {
                setColor(chosen);
            }
        });
    }

    public Color getColor() {
        return color;
    }

    public void setColor(Color color) {
        Color old = this.color;
        this.color = new Color(color.getRGB());
        updateText();
        repaint();
        firePropertyChange("color", old, this.color);
    }

    private void updateText() {
        setText(ProjectIO.toHex(color, "#"));
    }
}
