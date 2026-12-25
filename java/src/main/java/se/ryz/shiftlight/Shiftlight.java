// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Desktop application for designing shift light effects and programming the Arduino. */
public class Shiftlight extends JFrame {
    private final AppModel model = new AppModel();
    private final AppConfig config = AppConfig.load();
    private final SerialPortComboBox portBox = new SerialPortComboBox();
    private final JButton programButton = new JButton("Program");
    private final JToggleButton shiftLightMode = new JToggleButton("Shift light");
    private final JToggleButton welcomeMode = new JToggleButton("Welcome pattern");
    private final JSpinner welcomeDuration = new JSpinner(
            new SpinnerNumberModel(3.0, 0.0, Project.MAX_WELCOME_MS / 1000.0, 0.1));
    private boolean updatingModeControls;
    private final JMenuItem undoItem = new JMenuItem("Undo");
    private final JMenuItem redoItem = new JMenuItem("Redo");
    private final JLabel status = new JLabel(" ");
    private final JCheckBox carStatsBox = new JCheckBox("Car");
    private final JLabel carStats = new JLabel();
    private final AtomicBoolean carStatsQueued = new AtomicBoolean();
    private final JMenuItem recordItem = new JMenuItem("Record RPM…");
    private volatile boolean recording;
    // RPM recording state, only used on serialThread.
    private RpmRecorder recorder;
    private File recordingFile;
    private long recordingRenewedAt;
    private long recordingStatusAt;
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
        JPanel carPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        carStatsBox.setToolTipText("<html>Show how often the Arduino asks the car for RPM and how often the car answers,"
                + "<br>updated every second. Connects to the Arduino (an Uno restarts when connected).</html>");
        carStatsBox.addActionListener(e -> {
            if (carStatsBox.isSelected()) {
                carStats.setText("Car: connecting…");
                queueCarStats();
            } else {
                carStats.setText("");
            }
        });
        carPanel.add(carStats);
        carPanel.add(carStatsBox);
        statusBar.add(carPanel, BorderLayout.EAST);
        add(statusBar, BorderLayout.SOUTH);

        model.addListener(new AppModel.Listener() {
            @Override
            public void projectChanged(boolean structural) {
                updateTitle();
            }

            @Override
            public void positionChanged() {
                if (simulator.liveCheckBox().isSelected()) {
                    queueRpmSend();
                }
            }

            @Override
            public void axisChanged() {
                updateModeControls();
            }

            @Override
            public void undoStateChanged() {
                updateUndoItems();
            }
        });
        simulator.liveCheckBox().addActionListener(e -> {
            if (simulator.liveCheckBox().isSelected()) {
                queueRpmSend();
            } else {
                stopLive();
            }
        });
        // The Arduino returns to normal operation after 2 s without a simulated position.
        new Timer(1000, e -> {
            if (simulator.liveCheckBox().isSelected()) {
                queueRpmSend();
            }
        }).start();
        new Timer(1000, e -> {
            if (carStatsBox.isSelected()) {
                queueCarStats();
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
        JMenu edit = new JMenu("Edit");
        undoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Z, mask));
        undoItem.addActionListener(e -> model.undo());
        redoItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_Z, mask | KeyEvent.SHIFT_DOWN_MASK));
        redoItem.addActionListener(e -> model.redo());
        edit.add(undoItem);
        edit.add(redoItem);
        if (!System.getProperty("os.name", "").toLowerCase().startsWith("mac")) {
            // Ctrl+Y is the usual redo key on Windows and Linux.
            getRootPane().registerKeyboardAction(e -> model.redo(),
                    KeyStroke.getKeyStroke(KeyEvent.VK_Y, mask), JComponent.WHEN_IN_FOCUSED_WINDOW);
        }
        bar.add(edit);
        updateUndoItems();
        JMenu arduino = new JMenu("Arduino");
        arduino.add(item("Program", null, this::program));
        arduino.add(item("Play welcome pattern", null, this::playWelcome));
        recordItem.addActionListener(e -> {
            if (recording) {
                stopRecording();
            } else {
                startRecording();
            }
        });
        arduino.add(recordItem);
        arduino.add(item("Show device info", null, this::showDeviceInfo));
        bar.add(arduino);
        return bar;
    }

    private void updateUndoItems() {
        undoItem.setEnabled(model.canUndo());
        redoItem.setEnabled(model.canRedo());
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
        programButton.setToolTipText("Send the shift light effects and the welcome pattern to the Arduino and store them in its memory");
        programButton.addActionListener(e -> program());
        bar.add(programButton);

        bar.addSeparator();
        bar.add(new JLabel(" Edit: "));
        ButtonGroup modes = new ButtonGroup();
        modes.add(shiftLightMode);
        modes.add(welcomeMode);
        shiftLightMode.setToolTipText("Effects shown while driving, by engine RPM");
        welcomeMode.setToolTipText("Animation played once when the Arduino is powered on");
        shiftLightMode.addActionListener(e -> model.setMode(AppModel.Mode.SHIFT_LIGHT));
        welcomeMode.addActionListener(e -> model.setMode(AppModel.Mode.WELCOME));
        bar.add(shiftLightMode);
        bar.add(welcomeMode);
        bar.add(new JLabel("  Duration (s): "));
        welcomeDuration.setEditor(new JSpinner.NumberEditor(welcomeDuration, "0.0"));
        welcomeDuration.setMaximumSize(new Dimension(70, 30));
        welcomeDuration.setToolTipText("Length of the welcome pattern, 0–5 s. 0 = no welcome pattern.");
        welcomeDuration.addChangeListener(e -> {
            if (!updatingModeControls) {
                model.setWelcomeDuration((int) Math.round(((Number) welcomeDuration.getValue()).doubleValue() * 1000));
            }
        });
        bar.add(welcomeDuration);
        updateModeControls();
        return bar;
    }

    /** Keeps the mode buttons and duration field in step with the model (e.g. after opening a file). */
    private void updateModeControls() {
        updatingModeControls = true;
        shiftLightMode.setSelected(!model.isWelcome());
        welcomeMode.setSelected(model.isWelcome());
        welcomeDuration.setValue(model.project().welcomeDurationMs / 1000.0);
        welcomeDuration.setEnabled(model.isWelcome());
        updatingModeControls = false;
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
        // Start in the folder last used to open or save, else the current file's folder, else the default.
        File dir = config.lastDirectory();
        if (dir == null && model.file() != null) {
            dir = model.file().getParentFile();
        }
        JFileChooser chooser = new JFileChooser(dir);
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
            config.setLastFile(f);
            updateTitle();
            status.setText("Opened " + f.getName());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not open " + f.getName() + ":\n" + e.getMessage(),
                    "Open", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Opens the file last opened or saved, if there is one; otherwise the default project stays. */
    private void openLastFile() {
        File f = config.lastFile();
        if (f == null) {
            return;
        }
        if (!f.isFile()) {
            status.setText("Last file " + f.getName() + " was not found; started a new project");
            return;
        }
        try {
            model.setProject(ProjectIO.load(f.toPath()), f);
            updateTitle();
            status.setText("Opened " + f.getName());
        } catch (IOException | RuntimeException e) {
            status.setText("Could not open last file " + f.getName() + ": " + e.getMessage());
        }
    }

    private boolean save() {
        if (model.file() == null) {
            return saveAs();
        }
        try {
            ProjectIO.save(model.project(), model.file().toPath());
            config.setLastFile(model.file());
            model.markSaved();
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
        if (recorder != null) {
            finishRecording(-1, "the connection was closed");
        }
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
                String done = "Programmed " + snapshot.effects.size() + " shift light effects and a "
                        + AppModel.seconds(snapshot.welcomeDurationMs) + " s welcome pattern with "
                        + snapshot.welcomeEffects.size() + " effects, for " + snapshot.leds.size() + " LEDs.";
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

    private void playWelcome() {
        String path = portBox.getSelectedPortPath();
        serialThread.submit(() -> {
            try {
                link(path).playWelcome();
                setStatus("Playing the welcome pattern stored on the Arduino");
            } catch (IOException e) {
                closeLink();
                setStatus(e.getMessage());
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, e.getMessage(), "Play welcome pattern", JOptionPane.ERROR_MESSAGE));
            }
        });
    }

    /**
     * Sends the latest simulator position (RPM, or welcome time); bursts of slider moves are
     * coalesced into one send.
     */
    private void queueRpmSend() {
        String path = portBox.getSelectedPortPath();
        if (!rpmSendQueued.compareAndSet(false, true)) {
            return;
        }
        serialThread.submit(() -> {
            rpmSendQueued.set(false);
            try {
                int[] state = readPositionOnEdt();
                if (state[1] == 1) {
                    link(path).sendWelcomeTime(state[0]);
                } else {
                    link(path).sendRpm(state[0]);
                }
            } catch (IOException e) {
                closeLink();
                setStatus("Live preview stopped: " + e.getMessage());
                SwingUtilities.invokeLater(() -> simulator.liveCheckBox().setSelected(false));
            }
        });
    }

    /** Asks for a CSV file and records the Arduino's RPM readings into it until stopped. */
    private void startRecording() {
        String path = portBox.getSelectedPortPath();
        File dir = config.lastDirectory();
        JFileChooser chooser = new JFileChooser(dir);
        chooser.setDialogTitle("Record RPM to");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV files (*.csv)", "csv"));
        chooser.setSelectedFile(new File(dir, "rpm-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File chosen = chooser.getSelectedFile();
        File f = chosen.getName().toLowerCase().endsWith(".csv") ? chosen
                : new File(chosen.getParentFile(), chosen.getName() + ".csv");
        if (f.exists() && JOptionPane.showConfirmDialog(this, f.getName() + " exists. Replace it?", "Record RPM",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        config.setLastDirectory(f.getAbsoluteFile().getParentFile());
        recording = true;
        recordItem.setText("Stop recording RPM");
        serialThread.submit(() -> {
            try {
                ArduinoLink l = link(path);
                recorder = new RpmRecorder(Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8));
                recordingFile = f;
                l.startLog(recorder::accept);
                recordingRenewedAt = recordingStatusAt = System.currentTimeMillis();
                setStatus("Recording RPM to " + f.getName() + "…");
                serialThread.submit(this::pumpRecording);
            } catch (IOException e) {
                String message = e.getMessage() != null && e.getMessage().contains("unknown cmd")
                        ? "Upload the new firmware to the Arduino to record RPM." : e.getMessage();
                finishRecording(-1, null);
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                        "Could not start recording:\n" + message, "Record RPM", JOptionPane.ERROR_MESSAGE));
            }
        });
    }

    /** One slice of recording on serialThread; queues the next so other serial work can run in between. */
    private void pumpRecording() {
        if (recorder == null || link == null) {
            return;
        }
        try {
            link.readLog(100);
            long now = System.currentTimeMillis();
            if (now - recordingRenewedAt >= 1000) {
                link.startLog(recorder::accept);   // the firmware stops after 3 s without renewal
                recordingRenewedAt = now;
            }
            if (recorder.error() != null) {
                throw recorder.error();
            }
            if (now - recordingStatusAt >= 500) {
                recordingStatusAt = now;
                setStatus("Recording RPM to " + recordingFile.getName() + ": " + recorder.readings()
                        + " readings, " + recorder.frames() + " frame values");
            }
            serialThread.submit(this::pumpRecording);
        } catch (IOException e) {
            boolean fileFailed = recorder.error() != null;
            finishRecording(-1, e.getMessage());
            if (!fileFailed) {
                closeLink();   // the connection failed
            }
        }
    }

    private void stopRecording() {
        serialThread.submit(() -> {
            if (recorder == null) {
                return;
            }
            int dropped = -1;
            try {
                if (link != null) {
                    dropped = link.stopLog();
                }
            } catch (IOException e) {
                // the file is still worth keeping
            }
            finishRecording(dropped, null);
        });
    }

    /** Closes the recording file and reports what was recorded. On serialThread. */
    private void finishRecording(int dropped, String reason) {
        RpmRecorder r = recorder;
        File f = recordingFile;
        recorder = null;
        recordingFile = null;
        recording = false;
        SwingUtilities.invokeLater(() -> recordItem.setText("Record RPM…"));
        if (r == null) {
            return;
        }
        String text = "Recorded " + r.readings() + " readings and " + r.frames() + " frame values to " + f.getName();
        if (dropped > 0) {
            text += " (" + dropped + " lines skipped by the Arduino)";
        }
        try {
            r.close();
        } catch (IOException e) {
            text = "Could not finish " + f.getName() + ": " + e.getMessage();
        }
        if (reason != null) {
            text += "; stopped because " + reason;
        }
        setStatus(text);
    }

    /** Asks the Arduino for its RPM polling statistics and shows them; at most one request waiting. */
    private void queueCarStats() {
        String path = portBox.getSelectedPortPath();
        if (!carStatsQueued.compareAndSet(false, true)) {
            return;
        }
        serialThread.submit(() -> {
            carStatsQueued.set(false);
            String text;
            boolean stop = false;
            try {
                text = ArduinoLink.describeCarStats(link(path).carStats());
            } catch (IOException e) {
                stop = true;
                if (e.getMessage() != null && e.getMessage().contains("unknown cmd")) {
                    text = "Car: upload the new firmware to see this";
                } else {
                    closeLink();
                    text = "Car: " + e.getMessage();
                }
            }
            String shown = text;
            boolean uncheck = stop;
            SwingUtilities.invokeLater(() -> {
                if (!carStatsBox.isSelected()) {
                    return;  // switched off while the request was on its way
                }
                carStats.setText(shown);
                if (uncheck) {
                    carStatsBox.setSelected(false);
                }
            });
        });
    }

    /** {position, 1 if welcome mode}. */
    private int[] readPositionOnEdt() {
        int[] state = new int[2];
        Runnable read = () -> {
            state[0] = model.position();
            state[1] = model.isWelcome() ? 1 : 0;
        };
        try {
            SwingUtilities.invokeAndWait(read);
        } catch (Exception e) {
            read.run();
        }
        return state;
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
            Shiftlight app = new Shiftlight();
            app.openLastFile();
            app.setVisible(true);
        });
    }
}
