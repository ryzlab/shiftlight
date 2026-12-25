// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.fazecast.jSerialComm.SerialPort;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Closeable;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

/**
 * Serial connection to the shift light firmware. One JSON object per line in both directions;
 * every command is answered with {"ok":true,...} or {"ok":false,"error":"..."}. Lines that are not
 * such answers (debug output) are ignored.
 *
 * <pre>
 * {"cmd":"hello"}                                   -> {"ok":true,"fw":"shiftlight","maxLeds":64,"maxEffects":44,...}
 * {"cmd":"begin","leds":13,"effects":2,"welcome":3,"welcomeMs":3000} -> {"ok":true}
 * {"cmd":"effect","leds":"0B","rpm":[1000,2000],"color":["0000FF","FF0000"],
 *  "pattern":"blink","interval":[1000,100]}        -> {"ok":true}   (once per effect, in order)
 * {"cmd":"end"}                                     -> {"ok":true}   (program stored in EEPROM)
 * {"cmd":"rpm","rpm":4500}                          -> {"ok":true}   (simulated RPM for 2 s, -1 = stop)
 * {"cmd":"time","ms":1200}                          -> {"ok":true}   (show the welcome pattern at 1.2 s for 2 s)
 * {"cmd":"play"}                                    -> {"ok":true}   (play the welcome pattern now)
 * {"cmd":"stats"}  -> {"ok":true,"can":true,"requests":42,"answers":42,"failed":0,"rpm":3150,"source":2024,"direct":true}
 *                     (RPM requests to the car in the last second; rpm is the last answer used, -1 = none;
 *                      source the CAN ID of the control unit used, 0 = none yet; direct: asked alone)
 * {"cmd":"log","on":true}                           -> {"ok":true,"dropped":0}
 *     (RPM recording, renewed at least every 3 s: the firmware then sends {"r":[micros,canId,rpm]}
 *      for every answer from the car and {"f":[micros,rpm]} when the RPM used for the LEDs changes;
 *      "on":false stops it, "dropped" counts lines skipped because the serial buffer was full)
 * </pre>
 * "leds" in an effect is a hex bit mask: bit n is LED n+1. The shift light effects are sent first,
 * then the welcome effects, whose "rpm" pair holds start and end time in ms.
 */
public class ArduinoLink implements Closeable {
    public static final int BAUD_RATE = 115200;
    /** Limits of the firmware (MAX_LEDS / MAX_EFFECTS in Effects.h). */
    public static final int MAX_LEDS = 64;
    /** Shift light and welcome effects together, on boards with more RAM (e.g. Nano R4); 48 on an Uno or Nano. The connected board reports its real limit. */
    public static final int MAX_EFFECTS = 255;

    private final SerialPort port;
    private final StringBuilder buffer = new StringBuilder();
    private JsonObject info;
    /** Receives RPM recording lines ({"r":...} and {"f":...}), also those that arrive during send(). */
    private Consumer<String> logListener;

    private ArduinoLink(SerialPort port) {
        this.port = port;
    }

    public String portPath() {
        return port.getSystemPortPath();
    }

    /** Opens the port and waits for the firmware to answer (the Arduino resets when the port opens). */
    public static ArduinoLink open(String portPath) throws IOException {
        SerialPort port = SerialPort.getCommPort(portPath);
        port.setComPortParameters(BAUD_RATE, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 50, 0);
        if (!port.openPort()) {
            throw new IOException("Could not open " + portPath);
        }
        ArduinoLink link = new ArduinoLink(port);
        try {
            link.handshake();
            return link;
        } catch (IOException e) {
            link.close();
            throw e;
        }
    }

    private void handshake() throws IOException {
        // Give the bootloader time to start the sketch; it prints {"ready":true} when up.
        long readyDeadline = System.currentTimeMillis() + 2500;
        while (System.currentTimeMillis() < readyDeadline) {
            String line = readLine(readyDeadline);
            if (line != null && line.contains("\"ready\"")) {
                break;
            }
        }
        IOException last = null;
        for (int attempt = 0; attempt < 6; attempt++) {
            try {
                info = send(command("hello"), 700);
                if (!"shiftlight".equals(info.has("fw") ? info.get("fw").getAsString() : null)) {
                    throw new IOException("The device on " + portPath() + " is not running the shift light firmware");
                }
                return;
            } catch (IOException e) {
                last = e;
            }
        }
        throw new IOException("No answer from the shift light on " + portPath()
                + ". Is the firmware uploaded?" + (last != null ? " (" + last.getMessage() + ")" : ""));
    }

    /** The answer to "hello": firmware limits and what is currently stored. */
    public JsonObject info() {
        return info;
    }

    public static JsonObject command(String name) {
        JsonObject o = new JsonObject();
        o.addProperty("cmd", name);
        return o;
    }

    /** Sends a command and waits for its answer. Throws if the firmware reports an error. */
    public synchronized JsonObject send(JsonObject cmd, long timeoutMs) throws IOException {
        // A lone newline first: the firmware pauses LED updates (which block interrupts and can
        // drop serial bytes) as soon as it sees traffic.
        write("\n");
        sleep(15);
        if (logListener == null) {
            buffer.setLength(0);
        } else {
            // While recording, earlier output is recording lines: pass on the complete ones and
            // keep a partial last line, which the next read completes.
            passOnLogLines();
        }
        write(cmd + "\n");
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            String line = readLine(deadline);
            if (line == null) {
                throw new IOException("Timeout waiting for answer to " + cmd.get("cmd").getAsString());
            }
            if (!line.startsWith("{")) {
                continue;
            }
            if (isLogLine(line)) {
                if (logListener != null) {
                    logListener.accept(line);
                }
                continue;
            }
            JsonObject answer;
            try {
                answer = JsonParser.parseString(line).getAsJsonObject();
            } catch (RuntimeException e) {
                continue;
            }
            if (!answer.has("ok")) {
                continue;
            }
            if (!answer.get("ok").getAsBoolean()) {
                throw new IOException("Arduino: " + (answer.has("error") ? answer.get("error").getAsString() : "error"));
            }
            return answer;
        }
    }

    /** Stores all effects in the Arduino's EEPROM. */
    public void program(Project project, Consumer<String> progress) throws IOException {
        int maxLeds = info.has("maxLeds") ? info.get("maxLeds").getAsInt() : MAX_LEDS;
        int maxEffects = info.has("maxEffects") ? info.get("maxEffects").getAsInt() : MAX_EFFECTS;
        if (project.leds.size() > maxLeds) {
            throw new IOException("Too many LEDs: " + project.leds.size() + " (the Arduino supports " + maxLeds + ")");
        }
        int total = project.effects.size() + project.welcomeEffects.size();
        if (total > maxEffects) {
            throw new IOException("Too many effects: " + total + " shift light and welcome effects together"
                    + " (the Arduino can store " + maxEffects + ")");
        }
        JsonObject begin = command("begin");
        begin.addProperty("leds", project.leds.size());
        begin.addProperty("effects", project.effects.size());
        begin.addProperty("welcome", project.welcomeEffects.size());
        begin.addProperty("welcomeMs", project.welcomeDurationMs);
        send(begin, 2000);
        List<Effect> all = project.allEffects();
        for (int i = 0; i < all.size(); i++) {
            progress.accept("Sending effect " + (i + 1) + " of " + all.size() + "…");
            send(effectCommand(all.get(i)), 2000);
        }
        send(command("end"), 3000);
    }

    public static JsonObject effectCommand(Effect e) {
        JsonObject o = command("effect");
        BigInteger mask = BigInteger.ZERO;
        for (int led : e.leds) {
            mask = mask.setBit(led);
        }
        o.addProperty("leds", mask.toString(16).toUpperCase());
        o.add("rpm", pair(e.startRpm, e.endRpm));
        JsonArray colors = new JsonArray();
        colors.add(ProjectIO.toHex(e.startColor, ""));
        colors.add(ProjectIO.toHex(e.endColor, ""));
        o.add("color", colors);
        o.addProperty("pattern", e.pattern.id());
        o.add("interval", pair(e.startInterval, e.endInterval));
        return o;
    }

    private static JsonArray pair(int a, int b) {
        JsonArray arr = new JsonArray();
        arr.add(a);
        arr.add(b);
        return arr;
    }

    /** Sets the simulated RPM on the Arduino, -1 returns to the CAN bus reading. */
    public void sendRpm(int rpm) throws IOException {
        JsonObject o = command("rpm");
        o.addProperty("rpm", rpm);
        send(o, 1000);
    }

    /** Shows the welcome pattern at the given time on the Arduino, -1 returns to normal. */
    public void sendWelcomeTime(int ms) throws IOException {
        JsonObject o = command("time");
        o.addProperty("ms", ms);
        send(o, 1000);
    }

    /** Requests sent to the car and answers received in the last second; see {@link #describeCarStats}. */
    public JsonObject carStats() throws IOException {
        return send(command("stats"), 700);
    }

    /** Text for the Car readout, from the answer to "stats". */
    public static String describeCarStats(JsonObject stats) {
        if (!stats.has("can") || !stats.get("can").getAsBoolean()) {
            return "Car: CAN board not found";
        }
        int requests = stats.get("requests").getAsInt();
        int answers = stats.get("answers").getAsInt();
        int failed = stats.has("failed") ? stats.get("failed").getAsInt() : 0;
        int rpm = stats.get("rpm").getAsInt();
        StringBuilder text = new StringBuilder("Car: " + requests + " requests/s · " + answers + " answers/s");
        if (failed > 0) {
            text.append(" · ").append(failed).append(" not sent (CAN bus not connected?)");
        }
        if (requests > 0 && answers == 0) {
            text.append(" · no answer from the car");
        } else if (answers > 0 && rpm >= 0) {
            text.append(" · ").append(rpm).append(" rpm");
            long source = stats.has("source") ? stats.get("source").getAsLong() : 0;
            if (source > 0) {
                // The control unit whose answers are used; others may answer a broadcast request too.
                text.append(" from ").append(Long.toHexString(source).toUpperCase(java.util.Locale.ROOT));
                if (stats.has("direct") && !stats.get("direct").getAsBoolean()) {
                    text.append(" (asking all units)");
                }
            }
        }
        return text.toString();
    }

    /**
     * Starts RPM recording, or renews it (the firmware stops after 3 s without renewal). Recording
     * lines go to listener, during {@link #readLog} and also while other commands are sent.
     * Returns how many lines the firmware has skipped so far.
     */
    public int startLog(Consumer<String> listener) throws IOException {
        logListener = listener;
        JsonObject cmd = command("log");
        cmd.addProperty("on", true);
        return dropped(send(cmd, 700));
    }

    /** Stops RPM recording and passes on the lines still on their way. Returns the skipped lines. */
    public int stopLog() throws IOException {
        try {
            JsonObject cmd = command("log");
            cmd.addProperty("on", false);
            int dropped = dropped(send(cmd, 700));
            readLog(50);
            return dropped;
        } finally {
            logListener = null;
        }
    }

    /** Reads recording lines for up to ms milliseconds, passing them to the listener. */
    public void readLog(long ms) throws IOException {
        long deadline = System.currentTimeMillis() + ms;
        String line;
        while ((line = readLine(deadline)) != null) {
            if (logListener != null && isLogLine(line)) {
                logListener.accept(line);
            }
        }
    }

    private static int dropped(JsonObject reply) {
        return reply.has("dropped") ? reply.get("dropped").getAsInt() : 0;
    }

    private static boolean isLogLine(String line) {
        return line.startsWith("{\"r\":") || line.startsWith("{\"f\":");
    }

    private void passOnLogLines() {
        int nl;
        while ((nl = buffer.indexOf("\n")) >= 0) {
            String line = buffer.substring(0, nl).trim();
            buffer.delete(0, nl + 1);
            if (isLogLine(line)) {
                logListener.accept(line);
            }
        }
    }

    /** Plays the stored welcome pattern, as at power on. */
    public void playWelcome() throws IOException {
        send(command("play"), 1000);
    }

    private void write(String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.US_ASCII);
        if (port.writeBytes(bytes, bytes.length) != bytes.length) {
            throw new IOException("Write to " + portPath() + " failed");
        }
    }

    /** Reads one line, or returns null when the deadline passes. */
    private String readLine(long deadline) throws IOException {
        byte[] chunk = new byte[256];
        while (true) {
            int nl = buffer.indexOf("\n");
            if (nl >= 0) {
                String line = buffer.substring(0, nl).trim();
                buffer.delete(0, nl + 1);
                if (line.isEmpty()) {
                    continue;
                }
                return line;
            }
            if (System.currentTimeMillis() >= deadline) {
                return null;
            }
            int n = port.readBytes(chunk, chunk.length);
            if (n < 0) {
                throw new IOException("Connection to " + portPath() + " lost");
            }
            buffer.append(new String(chunk, 0, n, StandardCharsets.ISO_8859_1));
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        port.closePort();
    }
}
