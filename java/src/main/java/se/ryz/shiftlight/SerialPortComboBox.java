// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.fazecast.jSerialComm.SerialPort;

import javax.swing.JComboBox;
import javax.swing.Timer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Drop-down with the available serial ports. The list is refreshed every couple of seconds, so a
 * newly connected Arduino shows up (and is selected if nothing useful was selected) by itself.
 */
public class SerialPortComboBox extends JComboBox<SerialPortComboBox.PortItem> {

    public record PortItem(String path, String label, boolean likelyArduino) {
        @Override
        public String toString() {
            return label;
        }
    }

    private List<String> knownPaths = new ArrayList<>();

    public SerialPortComboBox() {
        setEditable(false);
        setPrototypeDisplayValue(new PortItem("", "cu.usbmodem14101 – Arduino Uno XX", false));
        refreshPorts();
        new Timer(2000, e -> {
            if (!isPopupVisible()) {
                refreshPorts();
            }
        }).start();
    }

    @Override
    public void showPopup() {
        refreshPorts();
        super.showPopup();
    }

    public void refreshPorts() {
        List<PortItem> items = new ArrayList<>();
        for (SerialPort port : SerialPort.getCommPorts()) {
            String name = port.getSystemPortName();
            // On macOS every device appears as both tty.* and cu.*; cu.* is the one to use.
            if (name.startsWith("tty.") || name.contains("Bluetooth") || name.contains("debug-console")) {
                continue;
            }
            String desc = port.getPortDescription();
            String lower = (name + " " + desc).toLowerCase(Locale.ROOT);
            boolean arduino = lower.contains("arduino") || lower.contains("usbmodem") || lower.contains("usbserial")
                    || lower.contains("ch340") || lower.contains("wch") || lower.contains("ttyacm") || lower.contains("ttyusb");
            String label = desc == null || desc.isBlank() || desc.equals(name) ? name : name + " – " + desc;
            items.add(new PortItem(port.getSystemPortPath(), label, arduino));
        }
        List<String> paths = items.stream().map(PortItem::path).toList();
        if (paths.equals(knownPaths)) {
            return;
        }
        PortItem selected = (PortItem) getSelectedItem();
        List<String> previous = knownPaths;
        knownPaths = paths;
        removeAllItems();
        items.forEach(this::addItem);

        PortItem keep = null;
        if (selected != null) {
            keep = items.stream().filter(i -> i.path().equals(selected.path())).findFirst().orElse(null);
        }
        // Prefer a newly plugged in Arduino, then the previous selection, then any Arduino-like port.
        PortItem fresh = items.stream().filter(i -> i.likelyArduino() && !previous.contains(i.path())).findFirst().orElse(null);
        if (fresh != null && (keep == null || !keep.likelyArduino()) && !previous.isEmpty()) {
            setSelectedItem(fresh);
        } else if (keep != null) {
            setSelectedItem(keep);
        } else {
            items.stream().filter(PortItem::likelyArduino).findFirst().ifPresent(this::setSelectedItem);
        }
    }

    public String getSelectedPortPath() {
        PortItem item = (PortItem) getSelectedItem();
        return item == null ? null : item.path();
    }
}
