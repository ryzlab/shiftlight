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
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Hashtable;

/** LED preview driven by an RPM slider (0–9999), optionally sweeping the RPM automatically. */
public class SimulatorPanel extends JPanel {
    private final AppModel model;
    private final EffectEngine engine = new EffectEngine();
    private final LedPreview preview;
    private final JSlider slider = new JSlider(0, Effect.MAX_RPM, 0);
    private final JLabel rpmLabel = new JLabel("0 rpm", SwingConstants.RIGHT);
    private final JToggleButton sweep = new JToggleButton("Sweep");
    private final JCheckBox live = new JCheckBox("Show on Arduino");
    private long lastFrame = System.nanoTime();
    private int sweepDirection = 1;

    public SimulatorPanel(AppModel model) {
        super(new BorderLayout(4, 4));
        this.model = model;
        this.preview = new LedPreview(model);
        setBorder(BorderFactory.createTitledBorder("Simulator"));

        slider.setMajorTickSpacing(1000);
        slider.setMinorTickSpacing(250);
        slider.setPaintTicks(true);
        Hashtable<Integer, JLabel> labels = new Hashtable<>();
        for (int rpm = 0; rpm <= 9000; rpm += 1000) {
            labels.put(rpm, new JLabel(rpm == 0 ? "0" : (rpm / 1000) + "k"));
        }
        labels.put(Effect.MAX_RPM, new JLabel("9999"));
        slider.setLabelTable(labels);
        slider.setPaintLabels(true);
        slider.addChangeListener(e -> model.setRpm(slider.getValue()));

        rpmLabel.setFont(rpmLabel.getFont().deriveFont(Font.BOLD, 22f));
        sweep.setToolTipText("Rev the engine up and down automatically");
        live.setToolTipText("Send the simulator RPM to the connected Arduino so the real LEDs follow the slider");

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.add(slider, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rpmLabel.setPreferredSize(new java.awt.Dimension(120, 30));
        right.add(rpmLabel);
        controls.add(right, BorderLayout.EAST);
        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        options.add(sweep);
        options.add(live);
        controls.add(options, BorderLayout.SOUTH);

        add(preview, BorderLayout.CENTER);
        add(controls, BorderLayout.SOUTH);

        model.addListener(new AppModel.Listener() {
            @Override
            public void rpmChanged() {
                if (slider.getValue() != model.rpm()) {
                    slider.setValue(model.rpm());
                }
                rpmLabel.setText(model.rpm() + " rpm");
            }

            @Override
            public void projectChanged(boolean structural) {
                preview.repaint();
            }
        });

        new Timer(16, e -> frame()).start();
    }

    /** Checkbox that enables sending the RPM to the Arduino; wired up by the main window. */
    public JCheckBox liveCheckBox() {
        return live;
    }

    private void frame() {
        long now = System.nanoTime();
        long dtMs = (now - lastFrame) / 1_000_000;
        if (dtMs <= 0) {
            return;
        }
        lastFrame += dtMs * 1_000_000;
        if (sweep.isSelected()) {
            int rpm = model.rpm() + sweepDirection * (int) (dtMs * 2.5);
            if (rpm >= Effect.MAX_RPM) {
                sweepDirection = -1;
            } else if (rpm <= 800) {
                sweepDirection = 1;
            }
            model.setRpm(rpm);
        }
        preview.setColors(engine.render(model.project(), model.rpm(), dtMs));
    }
}
