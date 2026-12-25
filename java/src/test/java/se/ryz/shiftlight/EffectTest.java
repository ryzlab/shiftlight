// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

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
        Color[] colors = engine.render(p.effects, p.leds.size(), 999, 0);
        for (Color c : colors) {
            assertEquals(Color.BLACK, c);
        }
        colors = engine.render(p.effects, p.leds.size(), 2001, 0);
        assertEquals(Color.BLACK, colors[0]);
    }

    @Test
    void blinksWithInterpolatedInterval() {
        Project p = example();
        EffectEngine engine = new EffectEngine();
        assertEquals(Color.BLUE, engine.render(p.effects, p.leds.size(), 1000, 0)[0]);
        assertEquals(Color.BLACK, engine.render(p.effects, p.leds.size(), 1000, 0)[2]);  // LED 3 not selected
        engine.render(p.effects, p.leds.size(), 1000, 600);                               // 0.6 of a 1 s cycle
        assertEquals(Color.BLACK, engine.render(p.effects, p.leds.size(), 1000, 0)[0]);
        engine.render(p.effects, p.leds.size(), 1000, 401);                               // past a full cycle
        assertEquals(Color.BLUE, engine.render(p.effects, p.leds.size(), 1000, 0)[3]);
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
        assertEquals(Color.GREEN, engine.render(p.effects, p.leds.size(), 500, 0)[0]);
        assertEquals(Color.BLUE, engine.render(p.effects, p.leds.size(), 1000, 0)[0]);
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

    @Test
    void welcomePatternRoundTripAndRenumbering() {
        Project p = example();
        Effect w = new Effect();
        w.leds.addAll(Set.of(1, 2));
        w.startRpm = 0;
        w.endRpm = 1500;
        p.welcomeEffects.add(w);
        p.welcomeDurationMs = 2500;

        JsonObject json = ProjectIO.toJson(p);
        JsonObject welcome = json.getAsJsonObject("welcome");
        assertEquals(2500, welcome.get("durationMs").getAsInt());
        assertEquals(1500, welcome.getAsJsonArray("effects").get(0).getAsJsonObject().get("endMs").getAsInt());
        assertEquals(json, ProjectIO.toJson(ProjectIO.fromJson(json)));

        p.removeLed(0);
        assertEquals(Set.of(0, 1), p.welcomeEffects.get(0).leds);
    }

    @Test
    void filesWithoutWelcomePatternStillLoad() {
        JsonObject json = ProjectIO.toJson(example());
        json.remove("welcome");
        Project p = ProjectIO.fromJson(json);
        assertEquals(0, p.welcomeDurationMs);
        assertEquals(0, p.welcomeEffects.size());
        assertEquals(1, p.effects.size());
    }

    @Test
    void shorterWelcomeDurationCutsEffects() {
        AppModel model = new AppModel();
        model.setMode(AppModel.Mode.WELCOME);
        model.setWelcomeDuration(1500);
        for (Effect e : model.project().welcomeEffects) {
            assertEquals(true, e.endRpm <= 1500 && e.startRpm <= e.endRpm);
        }
        assertEquals(new java.text.DecimalFormat("0.0").format(1.5) + " s", model.format(1500));
        assertEquals(1500, model.axisMax());
    }

    @Test
    void welcomeEffectsRenderByTime() {
        Project p = Project.createDefault();
        EffectEngine engine = new EffectEngine();
        assertEquals(Color.BLACK, engine.render(p.welcomeEffects, p.leds.size(), 0, 0)[0]);
        assertEquals(new Color(0, 255, 0), engine.render(p.welcomeEffects, p.leds.size(), 1000, 0)[0]);
    }
}
