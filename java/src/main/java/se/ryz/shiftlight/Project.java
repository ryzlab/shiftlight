// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * All LEDs and effects. LED number n (as shown to the user) is leds.get(n - 1).
 *
 * <p>The welcome pattern is played once at power on, before the shift light starts. Its effects
 * use the same {@link Effect} class with startRpm/endRpm holding times in milliseconds.
 */
public class Project {
    public static final int MAX_WELCOME_MS = 5000;

    public final List<Led> leds = new ArrayList<>();
    public final List<Effect> effects = new ArrayList<>();
    public final List<Effect> welcomeEffects = new ArrayList<>();
    public int welcomeDurationMs = 3000;

    /** A row of 13 LEDs with a few example effects. */
    public static Project createDefault() {
        Project p = new Project();
        for (int i = 0; i < 13; i++) {
            p.leds.add(new Led(40 + i * 40, 60));
        }
        p.effects.add(example(0, 4, 4000, 9999, new Color(0, 200, 0), new Color(0, 255, 0), Pattern.SOLID));
        p.effects.add(example(5, 8, 5500, 9999, new Color(255, 180, 0), new Color(255, 220, 0), Pattern.SOLID));
        p.effects.add(example(9, 12, 6500, 9999, new Color(255, 60, 0), new Color(255, 0, 0), Pattern.SOLID));
        Effect shift = example(0, 12, 7200, 9999, new Color(255, 0, 0), new Color(0, 0, 255), Pattern.BLINK);
        shift.startInterval = 300;
        shift.endInterval = 80;
        p.effects.add(shift);

        // Welcome: fade in green, turn red, fade out.
        p.welcomeEffects.add(example(0, 12, 0, 1000, Color.BLACK, new Color(0, 255, 0), Pattern.SOLID));
        p.welcomeEffects.add(example(0, 12, 1000, 2000, new Color(0, 255, 0), new Color(255, 0, 0), Pattern.SOLID));
        p.welcomeEffects.add(example(0, 12, 2000, 3000, new Color(255, 0, 0), Color.BLACK, Pattern.SOLID));
        p.welcomeDurationMs = 3000;
        return p;
    }

    private static Effect example(int fromLed, int toLed, int startRpm, int endRpm,
                                  Color start, Color end, Pattern pattern) {
        Effect e = new Effect();
        for (int i = fromLed; i <= toLed; i++) {
            e.leds.add(i);
        }
        e.startRpm = startRpm;
        e.endRpm = endRpm;
        e.startColor = start;
        e.endColor = end;
        e.pattern = pattern;
        return e;
    }

    /** Removes a LED; higher numbered LEDs move down one step, in the effects as well. */
    public int[] removeLed(int index) {
        int[] map = new int[leds.size()];
        for (int i = 0; i < map.length; i++) {
            map[i] = i < index ? i : (i == index ? -1 : i - 1);
        }
        leds.remove(index);
        remapEffects(map);
        return map;
    }

    /** Gives a LED a new number, shifting the LEDs in between. Effects follow their LEDs. */
    public int[] moveLed(int from, int to) {
        int[] map = new int[leds.size()];
        for (int i = 0; i < map.length; i++) {
            if (i == from) {
                map[i] = to;
            } else if (from < to && i > from && i <= to) {
                map[i] = i - 1;
            } else if (from > to && i >= to && i < from) {
                map[i] = i + 1;
            } else {
                map[i] = i;
            }
        }
        Led led = leds.remove(from);
        leds.add(to, led);
        remapEffects(map);
        return map;
    }

    private void remapEffects(int[] map) {
        for (Effect e : allEffects()) {
            Set<Integer> remapped = remap(e.leds, map);
            e.leds.clear();
            e.leds.addAll(remapped);
        }
    }

    /** Shift light and welcome effects together. */
    public List<Effect> allEffects() {
        List<Effect> all = new ArrayList<>(effects);
        all.addAll(welcomeEffects);
        return all;
    }

    /** Applies an old-to-new index map (-1 = removed) to a set of LED indices. */
    public static Set<Integer> remap(Set<Integer> indices, int[] map) {
        Set<Integer> result = new TreeSet<>();
        for (int i : indices) {
            if (i >= 0 && i < map.length && map[i] >= 0) {
                result.add(map[i]);
            }
        }
        return result;
    }
}
