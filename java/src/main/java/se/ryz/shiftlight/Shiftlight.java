package se.ryz.shiftlight;

import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Image;
import java.awt.Taskbar;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Desktop application for designing shift light effects and programming the Arduino. */
public class Shiftlight extends JFrame {
    private final AppModel model = new AppModel();
    private final SerialPortComboBox portBox = new SerialPortComboBox();
    private final JButton programButton = new JButton("Program");
    private final JLabel status = new JLabel(" ");
    private final SimulatorPanel simulator = new SimulatorPanel(model);

    /** All serial communication runs on this thread, one operation at a time. */
    private final ExecutorService serialThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "serial");
        t.setDaemon(true);
        return t;
    });
    private ArduinoLink link;  // only used on serialThread
    private final AtomicBoolean rpmSendQueued = new AtomicBoolean();

    public Shiftlight() {
        super("Shift light");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }
        });

        setJMenuBar(createMenuBar());
        add(createToolBar(), BorderLayout.NORTH);

        LedLayoutCanvas canvas = new LedLayoutCanvas(model);
        JPanel layoutPanel = new JPanel(new BorderLayout());
        layoutPanel.setBorder(BorderFactory.createTitledBorder("LED layout – numbers are the order in the strip"));
        JPanel layoutTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JButton addLed = new JButton("Add LED");
        addLed.addActionListener(e -> canvas.addLedAfterLast());
        JButton all = new JButton("Select all");
        all.addActionListener(e -> {
            List<Integer> leds = new ArrayList<>();
            for (int i = 0; i < model.project().leds.size(); i++) {
                leds.add(i);
            }
            model.setSelectedLeds(leds);
        });
        JButton none = new JButton("Select none");
        none.addActionListener(e -> model.setSelectedLeds(List.of()));
        JLabel hint = new JLabel("Click: toggle · Drag: move · Double-click: add · Right-click: renumber/delete");
        hint.setFont(hint.getFont().deriveFont(11f));
        layoutTools.add(addLed);
        layoutTools.add(all);
        layoutTools.add(none);
        layoutTools.add(hint);
        layoutPanel.add(layoutTools, BorderLayout.NORTH);
        JScrollPane canvasScroll = new JScrollPane(canvas);
        canvasScroll.setPreferredSize(new Dimension(620, 200));
        layoutPanel.add(canvasScroll, BorderLayout.CENTER);
        layoutPanel.add(new EffectEditorPanel(model), BorderLayout.SOUTH);

        JSplitPane top = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, layoutPanel, simulator);
        top.setResizeWeight(0.55);
        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, new TimelinePanel(model));
        main.setResizeWeight(0.45);
        add(main, BorderLayout.CENTER);

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        statusBar.add(status, BorderLayout.CENTER);
        add(statusBar, BorderLayout.SOUTH);

        model.addListener(new AppModel.Listener() {
            @Override
            public void projectChanged(boolean structural) {
                updateTitle();
            }

            @Override
            public void rpmChanged() {
                if (simulator.liveCheckBox().isSelected()) {
                    queueRpmSend();
                }
            }
        });
        simulator.liveCheckBox().addActionListener(e -> {
            if (simulator.liveCheckBox().isSelected()) {
                queueRpmSend();
            } else {
                stopLive();
            }
        });
        // The Arduino falls back to the CAN reading after 2 s without a simulated RPM.
        new Timer(1000, e -> {
            if (simulator.liveCheckBox().isSelected()) {
                queueRpmSend();
            }
        }).start();
        portBox.addActionListener(e -> serialThread.submit(this::closeLink));

        setAppIcon();
        updateTitle();
        setSize(1400, 950);
        setLocationRelativeTo(null);
    }

    /** Window icon, and the Dock/taskbar icon when started with gradlew run (the packaged app has its own). */
    private void setAppIcon() {
        List<Image> icons = new ArrayList<>();
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            URL url = Shiftlight.class.getResource("/icons/icon-" + size + ".png");
            if (url != null) {
                icons.add(new ImageIcon(url).getImage());
            }
        }
        if (icons.isEmpty()) {
            return;
        }
        setIconImages(icons);
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            try {
                Taskbar.getTaskbar().setIconImage(icons.get(icons.size() - 1));
            } catch (UnsupportedOperationException | SecurityException ignored) {
                // not available on this platform
            }
        }
    }

    private JMenuBar createMenuBar() {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenuBar bar = new JMenuBar();
        JMenu file = new JMenu("File");
        file.add(item("New", KeyStroke.getKeyStroke(KeyEvent.VK_N, mask), this::newProject));
        file.add(item("Open…", KeyStroke.getKeyStroke(KeyEvent.VK_O, mask), this::open));
        file.add(item("Save", KeyStroke.getKeyStroke(KeyEvent.VK_S, mask), this::save));
        file.add(item("Save As…", KeyStroke.getKeyStroke(KeyEvent.VK_S, mask | KeyEvent.SHIFT_DOWN_MASK), this::saveAs));
        file.addSeparator();
        file.add(item("Exit", KeyStroke.getKeyStroke(KeyEvent.VK_Q, mask), this::exit));
        bar.add(file);
        JMenu arduino = new JMenu("Arduino");
        arduino.add(item("Program", null, this::program));
        arduino.add(item("Show device info", null, this::showDeviceInfo));
        bar.add(arduino);
        return bar;
    }

    private static JMenuItem item(String text, KeyStroke key, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        if (key != null) {
            item.setAccelerator(key);
        }
        item.addActionListener(e -> action.run());
        return item;
    }

    private JToolBar createToolBar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(new JLabel(" Serial port: "));
        bar.add(portBox);
        portBox.setMaximumSize(portBox.getPreferredSize());
        bar.addSeparator();
        programButton.setToolTipText("Send all effects to the Arduino and store them in its memory");
        programButton.addActionListener(e -> program());
        bar.add(programButton);
        return bar;
    }

    // ---- Files ----

    private void updateTitle() {
        File f = model.file();
        setTitle("Shift light – " + (f == null ? "untitled" : f.getName()) + (model.isDirty() ? " *" : ""));
    }

    private boolean confirmDiscard() {
        if (!model.isDirty()) {
            return true;
        }
        int answer = JOptionPane.showConfirmDialog(this, "Save changes first?", "Unsaved changes",
                JOptionPane.YES_NO_CANCEL_OPTION);
        if (answer == JOptionPane.YES_OPTION) {
            return save();
        }
        return answer == JOptionPane.NO_OPTION;
    }

    private void newProject() {
        if (confirmDiscard()) {
            model.setProject(Project.createDefault(), null);
            updateTitle();
        }
    }

    private JFileChooser chooser() {
        JFileChooser chooser = new JFileChooser(model.file() != null ? model.file().getParentFile() : null);
        chooser.setFileFilter(new FileNameExtensionFilter("Shift light effects (*.json)", "json"));
        return chooser;
    }

    private void open() {
        if (!confirmDiscard()) {
            return;
        }
        JFileChooser chooser = chooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File f = chooser.getSelectedFile();
        try {
            model.setProject(ProjectIO.load(f.toPath()), f);
            updateTitle();
            status.setText("Opened " + f.getName());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not open " + f.getName() + ":\n" + e.getMessage(),
                    "Open", JOptionPane.ERROR_MESSAGE);
        }
    }

    private boolean save() {
        if (model.file() == null) {
            return saveAs();
        }
        try {
            ProjectIO.save(model.project(), model.file().toPath());
            model.setDirty(false);
            status.setText("Saved " + model.file().getName());
            return true;
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not save:\n" + e.getMessage(), "Save", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private boolean saveAs() {
        JFileChooser chooser = chooser();
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return false;
        }
        File f = chooser.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".json")) {
            f = new File(f.getParentFile(), f.getName() + ".json");
        }
        if (f.exists() && JOptionPane.showConfirmDialog(this, f.getName() + " exists. Replace it?", "Save As",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return false;
        }
        model.setFile(f);
        return save();
    }

    private void exit() {
        if (!confirmDiscard()) {
            return;
        }
        try {
            serialThread.submit(() -> {
                if (link != null && simulator.liveCheckBox().isSelected()) {
                    try {
                        link.sendRpm(-1);
                    } catch (IOException ignored) {
                        // closing anyway
                    }
                }
                closeLink();
            }).get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // closing anyway
        }
        dispose();
        System.exit(0);
    }

    // ---- Arduino ----

    /** Opens (or reuses) the connection to the selected port. Call on serialThread only. */
    private ArduinoLink link(String path) throws IOException {
        if (path == null) {
            throw new IOException("No serial port selected. Connect the Arduino and pick its port.");
        }
        if (link != null && link.portPath().equals(path)) {
            return link;
        }
        closeLink();
        setStatus("Connecting to " + path + "…");
        link = ArduinoLink.open(path);
        return link;
    }

    private void closeLink() {
        if (link != null) {
            link.close();
            link = null;
        }
    }

    private void setStatus(String text) {
        SwingUtilities.invokeLater(() -> status.setText(text));
    }

    private void program() {
        String path = portBox.getSelectedPortPath();
        // Work on a copy so edits during the transfer don't interfere.
        Project snapshot = ProjectIO.fromJson(ProjectIO.toJson(model.project()));
        programButton.setEnabled(false);
        serialThread.submit(() -> {
            try {
                ArduinoLink l = link(path);
                l.program(snapshot, this::setStatus);
                String done = "Programmed " + snapshot.effects.size() + " effects for " + snapshot.leds.size() + " LEDs.";
                setStatus(done);
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, done, "Program", JOptionPane.INFORMATION_MESSAGE));
            } catch (IOException e) {
                closeLink();
                setStatus("Programming failed: " + e.getMessage());
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, "Programming failed:\n" + e.getMessage(),
                        "Program", JOptionPane.ERROR_MESSAGE));
            } finally {
                SwingUtilities.invokeLater(() -> programButton.setEnabled(true));
            }
        });
    }

    private void showDeviceInfo() {
        String path = portBox.getSelectedPortPath();
        serialThread.submit(() -> {
            try {
                ArduinoLink l = link(path);
                String info = l.send(ArduinoLink.command("hello"), 1000).toString();
                setStatus("Connected to " + path);
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, info, "Device info", JOptionPane.INFORMATION_MESSAGE));
            } catch (IOException e) {
                closeLink();
                setStatus(e.getMessage());
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, e.getMessage(), "Device info", JOptionPane.ERROR_MESSAGE));
            }
        });
    }

    /** Sends the latest simulator RPM; bursts of slider moves are coalesced into one send. */
    private void queueRpmSend() {
        String path = portBox.getSelectedPortPath();
        if (!rpmSendQueued.compareAndSet(false, true)) {
            return;
        }
        serialThread.submit(() -> {
            rpmSendQueued.set(false);
            try {
                int rpm = readRpmOnEdt();
                link(path).sendRpm(rpm);
            } catch (IOException e) {
                closeLink();
                setStatus("Live preview stopped: " + e.getMessage());
                SwingUtilities.invokeLater(() -> simulator.liveCheckBox().setSelected(false));
            }
        });
    }

    private int readRpmOnEdt() {
        int[] rpm = new int[1];
        try {
            SwingUtilities.invokeAndWait(() -> rpm[0] = model.rpm());
        } catch (Exception e) {
            rpm[0] = model.rpm();
        }
        return rpm[0];
    }

    private void stopLive() {
        serialThread.submit(() -> {
            if (link != null) {
                try {
                    link.sendRpm(-1);
                } catch (IOException e) {
                    closeLink();
                }
            }
        });
    }

    public static void main(String[] args) {
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", "Shift light");
        SwingUtilities.invokeLater(() -> {
            FlatDarkLaf.setup();
            new Shiftlight().setVisible(true);
        });
    }
}
