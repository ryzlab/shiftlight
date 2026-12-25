// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * Settings for a new effect, or for the selected effect row. "Add effect" adds a row with the
 * selected LEDs and these settings; "Update effect" writes them into the selected row.
 */
public class EffectEditorPanel extends JPanel {
    private final AppModel model;
    private final JSpinner startRpm = new JSpinner();
    private final JSpinner endRpm = new JSpinner();
    private final JLabel startLabel = new JLabel();
    private final JLabel endLabel = new JLabel();
    private final ColorButton startColor = new ColorButton("Start color", Color.BLUE);
    private final ColorButton endColor = new ColorButton("End color", Color.RED);
    private final JComboBox<Pattern> pattern = new JComboBox<>(Pattern.values());
    private final JSpinner startInterval = intervalSpinner(1000);
    private final JSpinner endInterval = intervalSpinner(100);
    private final JLabel ledsLabel = new JLabel();
    private final JLabel editingLabel = new JLabel();
    private final JButton addButton = new JButton("Add effect");
    private final JButton updateButton = new JButton("Update effect");

    public EffectEditorPanel(AppModel model) {
        super(new GridBagLayout());
        this.model = model;
        setBorder(BorderFactory.createTitledBorder("Effect"));

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;

        c.gridy = 0;
        add(new JLabel("LEDs:"), at(c, 0));
        c.gridwidth = 5;
        c.fill = GridBagConstraints.HORIZONTAL;
        add(ledsLabel, at(c, 1));
        c.gridwidth = 1;
        c.fill = GridBagConstraints.NONE;

        c.gridy = 1;
        add(startLabel, at(c, 0));
        add(startRpm, at(c, 1));
        add(new JLabel("Start color:"), at(c, 2));
        add(startColor, at(c, 3));
        add(new JLabel("Start interval (ms):"), at(c, 4));
        add(startInterval, at(c, 5));

        c.gridy = 2;
        add(endLabel, at(c, 0));
        add(endRpm, at(c, 1));
        add(new JLabel("End color:"), at(c, 2));
        add(endColor, at(c, 3));
        add(new JLabel("End interval (ms):"), at(c, 4));
        add(endInterval, at(c, 5));

        c.gridy = 3;
        add(new JLabel("Pattern:"), at(c, 0));
        add(pattern, at(c, 1));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(addButton);
        buttons.add(updateButton);
        buttons.add(editingLabel);
        c.gridwidth = 4;
        add(buttons, at(c, 2));
        c.gridwidth = 1;

        // Filler so the form stays left aligned.
        c.gridy = 0;
        c.weightx = 1;
        add(new JLabel(), at(c, 6));

        pattern.addActionListener(e -> updateEnabled());
        editingLabel.setFont(editingLabel.getFont().deriveFont(Font.ITALIC));

        addButton.addActionListener(e -> addEffect());
        updateButton.addActionListener(e -> updateEffect());

        model.addListener(new AppModel.Listener() {
            @Override
            public void ledSelectionChanged() {
                updateLedsLabel();
            }

            @Override
            public void axisChanged() {
                configureAxis();
                Effect sel = model.selectedEffect();
                if (sel != null) {
                    load(sel);
                }
            }

            @Override
            public void effectSelectionChanged() {
                Effect sel = model.selectedEffect();
                if (sel != null) {
                    load(sel);
                }
                updateEnabled();
            }

            @Override
            public void projectChanged(boolean structural) {
                Effect sel = model.selectedEffect();
                // Keep the RPM fields in step when the row is dragged on the timeline.
                if (sel != null && !structural) {
                    setAxisValue(startRpm, sel.startRpm);
                    setAxisValue(endRpm, sel.endRpm);
                }
                updateEnabled();
            }
        });
        configureAxis();
        updateLedsLabel();
        updateEnabled();
    }

    private static GridBagConstraints at(GridBagConstraints c, int x) {
        c.gridx = x;
        return (GridBagConstraints) c.clone();
    }

    /** Start/end fields: RPM in shift light mode, seconds in steps of 0.1 for the welcome pattern. */
    private void configureAxis() {
        boolean welcome = model.isWelcome();
        startLabel.setText(welcome ? "Start time (s):" : "Start RPM:");
        endLabel.setText(welcome ? "End time (s):" : "End RPM:");
        int duration = model.project().welcomeDurationMs;
        int start = welcome ? 0 : 1000;
        int end = welcome ? Math.min(1000, duration) : 2000;
        configureAxisSpinner(startRpm, start);
        configureAxisSpinner(endRpm, end);
        String unit = welcome ? "time" : "RPM";
        startInterval.setToolTipText("Milliseconds for one full on/off cycle at the start " + unit);
        endInterval.setToolTipText("Milliseconds for one full on/off cycle at the end " + unit);
    }

    private void configureAxisSpinner(JSpinner s, int value) {
        if (model.isWelcome()) {
            double max = model.project().welcomeDurationMs / 1000.0;
            s.setModel(new SpinnerNumberModel(Math.min(value, model.project().welcomeDurationMs) / 1000.0, 0.0, max, 0.1));
            s.setEditor(new JSpinner.NumberEditor(s, "0.0"));
        } else {
            s.setModel(new SpinnerNumberModel(value, 0, Effect.MAX_RPM, 100));
            s.setEditor(new JSpinner.NumberEditor(s, "#"));
        }
    }

    /** Spinner value as RPM, or ms for the welcome pattern. */
    private int axisValue(JSpinner s) {
        Number n = (Number) s.getValue();
        return model.isWelcome() ? (int) Math.round(n.doubleValue() * 1000) : n.intValue();
    }

    private void setAxisValue(JSpinner s, int value) {
        s.setValue(model.isWelcome() ? (Object) (value / 1000.0) : (Object) value);
    }

    private static JSpinner intervalSpinner(int value) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(value, Effect.MIN_INTERVAL, 10000, 50));
        s.setEditor(new JSpinner.NumberEditor(s, "#"));
        return s;
    }

    private void load(Effect e) {
        setAxisValue(startRpm, e.startRpm);
        setAxisValue(endRpm, e.endRpm);
        startColor.setColor(e.startColor);
        endColor.setColor(e.endColor);
        pattern.setSelectedItem(e.pattern);
        startInterval.setValue(e.startInterval);
        endInterval.setValue(e.endInterval);
    }

    private void updateLedsLabel() {
        ledsLabel.setText(model.selectedLeds().isEmpty()
                ? "<html><i>Click LEDs in the layout to select them</i></html>"
                : Effect.describeLeds(model.selectedLeds()));
    }

    private void updateEnabled() {
        boolean interval = ((Pattern) pattern.getSelectedItem()).hasInterval();
        startInterval.setEnabled(interval);
        endInterval.setEnabled(interval);
        Effect sel = model.selectedEffect();
        updateButton.setEnabled(sel != null);
        editingLabel.setText(sel == null ? "" : "Selected: effect " + (model.effects().indexOf(sel) + 1));
    }

    /** Builds an effect from the form, or returns null after telling the user what is wrong. */
    private Effect fromForm() {
        if (model.selectedLeds().isEmpty()) {
            JOptionPane.showMessageDialog(this, "Select at least one LED by clicking it in the layout.");
            return null;
        }
        Effect e = new Effect();
        e.leds.addAll(model.selectedLeds());
        int a = axisValue(startRpm);
        int b = axisValue(endRpm);
        if (a > b) {
            JOptionPane.showMessageDialog(this, model.isWelcome()
                    ? "Start time must not be later than end time."
                    : "Start RPM must not be higher than end RPM.");
            return null;
        }
        e.startRpm = a;
        e.endRpm = b;
        e.startColor = startColor.getColor();
        e.endColor = endColor.getColor();
        e.pattern = (Pattern) pattern.getSelectedItem();
        e.startInterval = (Integer) startInterval.getValue();
        e.endInterval = (Integer) endInterval.getValue();
        return e;
    }

    private void addEffect() {
        Effect e = fromForm();
        if (e == null) {
            return;
        }
        if (model.project().allEffects().size() >= ArduinoLink.MAX_EFFECTS) {
            JOptionPane.showMessageDialog(this, "The firmware can store at most " + ArduinoLink.MAX_EFFECTS
                    + " effects, shift light and welcome pattern together (44 on an Uno or Nano).");
            return;
        }
        model.effects().add(e);
        model.fireProjectChanged(true);
        model.selectEffect(e);
    }

    private void updateEffect() {
        Effect sel = model.selectedEffect();
        Effect e = fromForm();
        if (sel == null || e == null) {
            return;
        }
        sel.copyValuesFrom(e);
        model.fireProjectChanged(false);
    }
}
