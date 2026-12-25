// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes project files. LED numbers in the file are 1-based, as shown in the UI.
 *
 * <pre>
 * {"format":"shiftlight","version":1,
 *  "leds":[{"x":40,"y":60}, ...],
 *  "effects":[{"leds":[1,2,4],"startRpm":1000,"endRpm":2000,"startColor":"#0000FF",
 *              "endColor":"#FF0000","pattern":"blink","startInterval":1000,"endInterval":100}],
 *  "welcome":{"durationMs":3000,"effects":[{"leds":[1,2],"startMs":0,"endMs":1000, ...}]}}
 * </pre>
 */
public final class ProjectIO {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ProjectIO() {
    }

    public static void save(Project project, Path file) throws IOException {
        Files.writeString(file, GSON.toJson(toJson(project)) + "\n", StandardCharsets.UTF_8);
    }

    public static Project load(Path file) throws IOException {
        try {
            return fromJson(JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (RuntimeException e) {
            throw new IOException("Not a valid shift light file: " + e.getMessage(), e);
        }
    }

    public static JsonObject toJson(Project project) {
        JsonObject root = new JsonObject();
        root.addProperty("format", "shiftlight");
        root.addProperty("version", 1);
        JsonArray leds = new JsonArray();
        for (Led led : project.leds) {
            JsonObject o = new JsonObject();
            o.addProperty("x", led.x);
            o.addProperty("y", led.y);
            leds.add(o);
        }
        root.add("leds", leds);
        root.add("effects", effectsToJson(project.effects, "startRpm", "endRpm"));
        JsonObject welcome = new JsonObject();
        welcome.addProperty("durationMs", project.welcomeDurationMs);
        welcome.add("effects", effectsToJson(project.welcomeEffects, "startMs", "endMs"));
        root.add("welcome", welcome);
        return root;
    }

    private static JsonArray effectsToJson(List<Effect> list, String startKey, String endKey) {
        JsonArray effects = new JsonArray();
        for (Effect e : list) {
            JsonObject o = new JsonObject();
            JsonArray numbers = new JsonArray();
            e.leds.forEach(i -> numbers.add(i + 1));
            o.add("leds", numbers);
            o.addProperty(startKey, e.startRpm);
            o.addProperty(endKey, e.endRpm);
            o.addProperty("startColor", toHex(e.startColor, "#"));
            o.addProperty("endColor", toHex(e.endColor, "#"));
            o.addProperty("pattern", e.pattern.id());
            o.addProperty("startInterval", e.startInterval);
            o.addProperty("endInterval", e.endInterval);
            effects.add(o);
        }
        return effects;
    }

    public static Project fromJson(JsonObject root) {
        Project p = new Project();
        for (JsonElement el : root.getAsJsonArray("leds")) {
            JsonObject o = el.getAsJsonObject();
            p.leds.add(new Led(o.get("x").getAsInt(), o.get("y").getAsInt()));
        }
        p.effects.addAll(effectsFromJson(root.getAsJsonArray("effects"), p.leds.size(), "startRpm", "endRpm", Effect.MAX_RPM));
        // Files from before the welcome pattern have no "welcome" object.
        p.welcomeDurationMs = 0;
        if (root.has("welcome")) {
            JsonObject welcome = root.getAsJsonObject("welcome");
            p.welcomeDurationMs = clamp(welcome.get("durationMs").getAsInt(), 0, Project.MAX_WELCOME_MS);
            p.welcomeEffects.addAll(effectsFromJson(welcome.getAsJsonArray("effects"), p.leds.size(),
                    "startMs", "endMs", p.welcomeDurationMs));
        }
        return p;
    }

    private static List<Effect> effectsFromJson(JsonArray array, int ledCount, String startKey, String endKey, int max) {
        List<Effect> list = new ArrayList<>();
        for (JsonElement el : array) {
            JsonObject o = el.getAsJsonObject();
            Effect e = new Effect();
            for (JsonElement n : o.getAsJsonArray("leds")) {
                int index = n.getAsInt() - 1;
                if (index >= 0 && index < ledCount) {
                    e.leds.add(index);
                }
            }
            e.startRpm = clamp(o.get(startKey).getAsInt(), 0, max);
            e.endRpm = clamp(o.get(endKey).getAsInt(), e.startRpm, max);
            e.startColor = fromHex(o.get("startColor").getAsString());
            e.endColor = fromHex(o.get("endColor").getAsString());
            e.pattern = Pattern.fromId(o.get("pattern").getAsString());
            if (o.has("startInterval")) {
                e.startInterval = clamp(o.get("startInterval").getAsInt(), Effect.MIN_INTERVAL, Effect.MAX_INTERVAL);
            }
            if (o.has("endInterval")) {
                e.endInterval = clamp(o.get("endInterval").getAsInt(), Effect.MIN_INTERVAL, Effect.MAX_INTERVAL);
            }
            list.add(e);
        }
        return list;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    public static String toHex(Color c, String prefix) {
        return String.format("%s%02X%02X%02X", prefix, c.getRed(), c.getGreen(), c.getBlue());
    }

    public static Color fromHex(String hex) {
        String s = hex.startsWith("#") ? hex.substring(1) : hex;
        return new Color(Integer.parseInt(s, 16));
    }
}
