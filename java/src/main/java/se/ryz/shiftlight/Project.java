package se.ryz.shiftlight;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** All LEDs and effects. LED number n (as shown to the user) is leds.get(n - 1). */
public class Project {
    public final List<Led> leds = new ArrayList<>();
    public final List<Effect> effects = new ArrayList<>();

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
        for (Effect e : effects) {
            Set<Integer> remapped = remap(e.leds, map);
            e.leds.clear();
            e.leds.addAll(remapped);
        }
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
