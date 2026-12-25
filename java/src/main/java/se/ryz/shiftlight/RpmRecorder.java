// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Closeable;
import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

/**
 * Writes the firmware's RPM recording lines to a CSV file:
 *
 * <pre>
 * time_ms,kind,can_id,rpm
 * 0.000,reading,7E8,845
 * 3.120,frame,,845
 * </pre>
 *
 * "reading" is an RPM answer from the car (can_id: the control unit that sent it), "frame" the RPM
 * the LEDs were drawn with when it changed (the reading extrapolated to that moment). Times are in
 * ms from the first line, from the Arduino's micros(), which wraps every 71 minutes: the wrap is
 * undone here.
 */
public class RpmRecorder implements Closeable {
    private final Writer out;
    private boolean started;
    private long lastMicros;
    private long elapsedMicros;
    private int readings;
    private int frames;
    private IOException error;

    public RpmRecorder(Writer out) throws IOException {
        this.out = out;
        out.write("time_ms,kind,can_id,rpm\n");
    }

    /** Takes one recording line from the firmware; lines it does not understand are skipped. */
    public void accept(String line) {
        if (error != null) {
            return;
        }
        try {
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            if (o.has("r")) {
                JsonArray a = o.getAsJsonArray("r");
                write(a.get(0).getAsLong(), "reading",
                        Long.toHexString(a.get(1).getAsLong()).toUpperCase(Locale.ROOT), a.get(2).getAsInt());
                readings++;
            } else if (o.has("f")) {
                JsonArray a = o.getAsJsonArray("f");
                write(a.get(0).getAsLong(), "frame", "", a.get(1).getAsInt());
                frames++;
            }
        } catch (IOException e) {
            error = e;
        } catch (RuntimeException e) {
            // A garbled line: skip it.
        }
    }

    private void write(long micros, String kind, String canId, int rpm) throws IOException {
        if (!started) {
            started = true;
            lastMicros = micros;
        }
        elapsedMicros += (micros - lastMicros) & 0xFFFFFFFFL;
        lastMicros = micros;
        out.write(String.format(Locale.ROOT, "%.3f,%s,%s,%d%n", elapsedMicros / 1000.0, kind, canId, rpm));
    }

    public int readings() {
        return readings;
    }

    public int frames() {
        return frames;
    }

    /** The first error writing the file, or null. */
    public IOException error() {
        return error;
    }

    @Override
    public void close() throws IOException {
        out.close();
    }
}
