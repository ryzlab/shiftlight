package se.ryz.shiftlight;

import java.awt.Color;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates all effects for an RPM, the same way as the Arduino firmware: effects are evaluated
 * in row order and a later row overrides earlier rows for the LEDs it affects. LEDs that no active
 * effect touches are off.
 */
public class EffectEngine {
    /** Position in the blink/fade cycle per effect, 0..65535 = one full cycle. */
    private final Map<Effect, Integer> phases = new IdentityHashMap<>();

    /** Computes the LED colors and advances blink/fade cycles by dtMs milliseconds. */
    public Color[] render(Project project, int rpm, long dtMs) {
        dtMs = Math.max(0, Math.min(1000, dtMs));
        Color[] colors = new Color[project.leds.size()];
        Arrays.fill(colors, Color.BLACK);
        List<Effect> effects = project.effects;
        phases.keySet().retainAll(new java.util.HashSet<>(effects));
        for (Effect e : effects) {
            if (!e.isActive(rpm)) {
                phases.remove(e);  // restart the cycle when the effect becomes active again
                continue;
            }
            Color c = e.colorAt(rpm);
            int level = 255;
            if (e.pattern.hasInterval()) {
                int phase = phases.getOrDefault(e, 0);
                if (e.pattern == Pattern.BLINK) {
                    level = phase < 32768 ? 255 : 0;
                } else {
                    int tri = phase < 32768 ? (32767 - phase) * 2 : (phase - 32768) * 2;
                    level = tri >> 8;
                }
                long step = dtMs * 65536L / e.intervalAt(rpm);
                phases.put(e, (int) ((phase + step) & 0xFFFF));
            }
            Color lit = new Color(c.getRed() * level / 255, c.getGreen() * level / 255, c.getBlue() * level / 255);
            for (int led : e.leds) {
                if (led < colors.length) {
                    colors[led] = lit;
                }
            }
        }
        return colors;
    }
}
