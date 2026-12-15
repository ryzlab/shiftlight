package se.ryz.shiftlight;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EffectTest {

    /** The example from INSTRUCTIONS.md: LEDs 1, 2, 4 blink blue to red between 1000 and 2000 RPM. */
    private static Project example() {
        Project p = new Project();
        for (int i = 0; i < 5; i++) {
            p.leds.add(new Led(i * 40, 0));
        }
        Effect e = new Effect();
        e.leds.addAll(Set.of(0, 1, 3));
        e.startRpm = 1000;
        e.endRpm = 2000;
        e.startColor = Color.BLUE;
        e.endColor = Color.RED;
        e.pattern = Pattern.BLINK;
        e.startInterval = 1000;
        e.endInterval = 100;
        p.effects.add(e);
        return p;
    }

    @Test
    void interpolatesColorAndInterval() {
        Effect e = example().effects.get(0);
        assertEquals(Color.BLUE, e.colorAt(1000));
        assertEquals(new Color(127, 0, 128), e.colorAt(1500));
        assertEquals(Color.RED, e.colorAt(2000));
        assertEquals(1000, e.intervalAt(1000));
        assertEquals(550, e.intervalAt(1500));
        assertEquals(100, e.intervalAt(2000));
    }

    @Test
    void unaffectedOutsideRange() {
        Project p = example();
        EffectEngine engine = new EffectEngine();
        Color[] colors = engine.render(p, 999, 0);
        for (Color c : colors) {
            assertEquals(Color.BLACK, c);
        }
        colors = engine.render(p, 2001, 0);
        assertEquals(Color.BLACK, colors[0]);
    }

    @Test
    void blinksWithInterpolatedInterval() {
        Project p = example();
        EffectEngine engine = new EffectEngine();
        assertEquals(Color.BLUE, engine.render(p, 1000, 0)[0]);
        assertEquals(Color.BLACK, engine.render(p, 1000, 0)[2]);  // LED 3 not selected
        engine.render(p, 1000, 600);                               // 0.6 of a 1 s cycle
        assertEquals(Color.BLACK, engine.render(p, 1000, 0)[0]);
        engine.render(p, 1000, 401);                               // past a full cycle
        assertEquals(Color.BLUE, engine.render(p, 1000, 0)[3]);
    }

    @Test
    void laterRowsOverrideEarlierRows() {
        Project p = example();
        Effect solid = new Effect();
        solid.leds.add(0);
        solid.startRpm = 0;
        solid.endRpm = 9999;
        solid.startColor = Color.GREEN;
        solid.endColor = Color.GREEN;
        p.effects.add(0, solid);
        EffectEngine engine = new EffectEngine();
        assertEquals(Color.GREEN, engine.render(p, 500, 0)[0]);
        assertEquals(Color.BLUE, engine.render(p, 1000, 0)[0]);
    }

    @Test
    void removingLedRenumbersEffects() {
        Project p = example();
        p.removeLed(1);
        assertEquals(Set.of(0, 2), p.effects.get(0).leds);
        p.moveLed(0, 3);
        assertEquals(Set.of(1, 3), p.effects.get(0).leds);
    }

    @Test
    void fileRoundTrip() {
        Project p = example();
        JsonObject json = ProjectIO.toJson(p);
        assertEquals("[1,2,4]", json.getAsJsonArray("effects").get(0).getAsJsonObject().get("leds").toString());
        Project back = ProjectIO.fromJson(json);
        assertEquals(json, ProjectIO.toJson(back));
    }

    @Test
    void protocolEffectCommand() {
        JsonObject cmd = ArduinoLink.effectCommand(example().effects.get(0));
        assertEquals("{\"cmd\":\"effect\",\"leds\":\"B\",\"rpm\":[1000,2000],\"color\":[\"0000FF\",\"FF0000\"],"
                + "\"pattern\":\"blink\",\"interval\":[1000,100]}", cmd.toString());
    }

    @Test
    void describesLeds() {
        assertEquals("1, 2, 4", Effect.describeLeds(new java.util.TreeSet<>(Set.of(0, 1, 3))));
        assertEquals("1–5, 7", Effect.describeLeds(new java.util.TreeSet<>(Set.of(0, 1, 2, 3, 4, 6))));
    }
}
