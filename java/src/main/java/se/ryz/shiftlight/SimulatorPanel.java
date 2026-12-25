// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Hashtable;

/**
 * LED preview driven by a slider: RPM (0–9999) for the shift light, with an automatic sweep, or
 * time (0 to the duration) for the welcome pattern, with a play button that plays it once.
 */
public class SimulatorPanel extends JPanel {
    private final AppModel model;
    private final EffectEngine engine = new EffectEngine();
    private final LedPreview preview;
    private final JSlider slider = new JSlider(0, Effect.MAX_RPM, 0);
    private final JLabel valueLabel = new JLabel("0 rpm", SwingConstants.RIGHT);
    private final JToggleButton sweep = new JToggleButton("Sweep");
    private final JCheckBox live = new JCheckBox("Show on Arduino");
    private long lastFrame = System.nanoTime();
    private int sweepDirection = 1;

    public SimulatorPanel(AppModel model) {
        super(new BorderLayout(4, 4));
        this.model = model;
        this.preview = new LedPreview(model);
        setBorder(BorderFactory.createTitledBorder("Simulator"));

        slider.setPaintTicks(true);
        slider.setPaintLabels(true);
        slider.addChangeListener(e -> model.setPosition(slider.getValue()));

        valueLabel.setFont(valueLabel.getFont().deriveFont(Font.BOLD, 22f));
        live.setToolTipText("Send the simulator position to the connected Arduino so the real LEDs follow the slider");
        sweep.addActionListener(e -> {
            // Play the welcome pattern from the start, like at power on.
            if (sweep.isSelected() && model.isWelcome()) {
                model.setPosition(0);
            }
        });

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.add(slider, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        valueLabel.setPreferredSize(new Dimension(120, 30));
        right.add(valueLabel);
        controls.add(right, BorderLayout.EAST);
        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        options.add(sweep);
        options.add(live);
        controls.add(options, BorderLayout.SOUTH);

        add(preview, BorderLayout.CENTER);
        add(controls, BorderLayout.SOUTH);

        model.addListener(new AppModel.Listener() {
            @Override
            public void positionChanged() {
                if (slider.getValue() != model.position()) {
                    slider.setValue(model.position());
                }
                valueLabel.setText(model.format(model.position()));
            }

            @Override
            public void axisChanged() {
                configureAxis();
            }

            @Override
            public void projectChanged(boolean structural) {
                preview.repaint();
            }
        });
        configureAxis();

        new Timer(16, e -> frame()).start();
    }

    /** Checkbox that enables sending the position to the Arduino; wired up by the main window. */
    public JCheckBox liveCheckBox() {
        return live;
    }

    private void configureAxis() {
        boolean welcome = model.isWelcome();
        sweep.setSelected(false);
        sweep.setText(welcome ? "Play" : "Sweep");
        sweep.setToolTipText(welcome ? "Play the welcome pattern once, as at power on" : "Rev the engine up and down automatically");
        Hashtable<Integer, JLabel> labels = new Hashtable<>();
        if (welcome) {
            int max = model.project().welcomeDurationMs;
            int step = max <= 2000 ? 500 : 1000;
            for (int ms = 0; ms <= max; ms += step) {
                labels.put(ms, new JLabel(AppModel.secondsShort(ms) + " s"));
            }
            slider.setMaximum(max);
            slider.setMajorTickSpacing(step);
            slider.setMinorTickSpacing(100);
        } else {
            for (int rpm = 0; rpm <= 9000; rpm += 1000) {
                labels.put(rpm, new JLabel(rpm == 0 ? "0" : (rpm / 1000) + "k"));
            }
            labels.put(Effect.MAX_RPM, new JLabel("9999"));
            slider.setMaximum(Effect.MAX_RPM);
            slider.setMajorTickSpacing(1000);
            slider.setMinorTickSpacing(250);
        }
        slider.setLabelTable(labels);
        slider.setValue(model.position());
        valueLabel.setText(model.format(model.position()));
    }

    private void frame() {
        long now = System.nanoTime();
        long dtMs = (now - lastFrame) / 1_000_000;
        if (dtMs <= 0) {
            return;
        }
        lastFrame += dtMs * 1_000_000;
        if (sweep.isSelected()) {
            if (model.isWelcome()) {
                int t = model.position() + (int) dtMs;
                model.setPosition(t);
                if (t >= model.project().welcomeDurationMs) {
                    sweep.setSelected(false);
                }
            } else {
                int rpm = model.position() + sweepDirection * (int) (dtMs * 2.5);
                if (rpm >= Effect.MAX_RPM) {
                    sweepDirection = -1;
                } else if (rpm <= 800) {
                    sweepDirection = 1;
                }
                model.setPosition(rpm);
            }
        }
        preview.setColors(engine.render(model.effects(), model.project().leds.size(), model.position(), dtMs));
    }
}
