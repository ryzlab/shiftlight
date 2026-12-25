// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

/** How the LEDs of an effect are lit. */
public enum Pattern {
    SOLID("solid", "Solid"),
    BLINK("blink", "Blink"),
    FADE("fade", "Fade");

    private final String id;
    private final String label;

    Pattern(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** Name used in files and in the serial protocol. */
    public String id() {
        return id;
    }

    public boolean hasInterval() {
        return this != SOLID;
    }

    public static Pattern fromId(String id) {
        for (Pattern p : values()) {
            if (p.id.equalsIgnoreCase(id)) {
                return p;
            }
        }
        throw new IllegalArgumentException("Unknown pattern: " + id);
    }

    @Override
    public String toString() {
        return label;
    }
}
