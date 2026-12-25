// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import java.awt.Color;
import java.util.Set;
import java.util.TreeSet;

/**
 * One effect row. Between startRpm and endRpm (inclusive) the selected LEDs are lit with a color
 * interpolated from startColor to endColor and, for blink and fade, a cycle interval interpolated
 * from startInterval to endInterval. Outside the range the effect does nothing.
 */
public class Effect {
    public static final int MAX_RPM = 9999;
    public static final int MIN_INTERVAL = 20;
    public static final int MAX_INTERVAL = 65535;

    /** 0-based LED indices (LED number - 1). */
    public final Set<Integer> leds = new TreeSet<>();
    public int startRpm = 1000;
    public int endRpm = 2000;
    public Color startColor = Color.BLUE;
    public Color endColor = Color.RED;
    public Pattern pattern = Pattern.SOLID;
    /** Milliseconds for one full on/off cycle. */
    public int startInterval = 1000;
    public int endInterval = 100;

    public Effect copy() {
        Effect e = new Effect();
        e.leds.addAll(leds);
        e.startRpm = startRpm;
        e.endRpm = endRpm;
        e.startColor = startColor;
        e.endColor = endColor;
        e.pattern = pattern;
        e.startInterval = startInterval;
        e.endInterval = endInterval;
        return e;
    }

    public void copyValuesFrom(Effect other) {
        leds.clear();
        leds.addAll(other.leds);
        startRpm = other.startRpm;
        endRpm = other.endRpm;
        startColor = other.startColor;
        endColor = other.endColor;
        pattern = other.pattern;
        startInterval = other.startInterval;
        endInterval = other.endInterval;
    }

    public boolean isActive(int rpm) {
        return rpm >= startRpm && rpm <= endRpm;
    }

    /**
     * Linear interpolation using the same integer arithmetic as the Arduino firmware, so the
     * simulator matches the real shift light.
     */
    long lerp(long from, long to, int rpm) {
        long span = endRpm - startRpm;
        if (span == 0) {
            return from;
        }
        return from + (to - from) * (rpm - startRpm) / span;
    }

    public Color colorAt(int rpm) {
        return new Color(
                (int) lerp(startColor.getRed(), endColor.getRed(), rpm),
                (int) lerp(startColor.getGreen(), endColor.getGreen(), rpm),
                (int) lerp(startColor.getBlue(), endColor.getBlue(), rpm));
    }

    public int intervalAt(int rpm) {
        return (int) Math.max(MIN_INTERVAL, lerp(startInterval, endInterval, rpm));
    }

    /** LED numbers as shown to the user, e.g. "1, 2, 4". */
    public static String describeLeds(Set<Integer> leds) {
        if (leds.isEmpty()) {
            return "none";
        }
        StringBuilder sb = new StringBuilder();
        int runStart = -1;
        int prev = -2;
        for (int led : leds) {
            if (led != prev + 1) {
                appendRun(sb, runStart, prev);
                runStart = led;
            }
            prev = led;
        }
        appendRun(sb, runStart, prev);
        return sb.toString();
    }

    private static void appendRun(StringBuilder sb, int from, int to) {
        if (from < 0) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(", ");
        }
        sb.append(from + 1);
        if (to > from + 1) {
            sb.append('–').append(to + 1);
        } else if (to == from + 1) {
            sb.append(", ").append(to + 1);
        }
    }
}
