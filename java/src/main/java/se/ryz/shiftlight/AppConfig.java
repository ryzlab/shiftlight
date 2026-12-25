// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

package se.ryz.shiftlight;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * User settings kept between runs, in ~/.shiftlight/config.json:
 *
 * <pre>
 * {"lastDirectory": "/Users/me/shiftlight/patterns",
 *  "lastFile": "/Users/me/shiftlight/patterns/shift-1.json"}
 * </pre>
 *
 * A missing or unreadable file just means default settings; settings are never worth stopping the
 * application for. Keys this version does not know are kept when the file is written.
 */
public class AppConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String LAST_DIRECTORY = "lastDirectory";
    private static final String LAST_FILE = "lastFile";

    private final Path file;
    private final JsonObject data;

    private AppConfig(Path file, JsonObject data) {
        this.file = file;
        this.data = data;
    }

    /** Settings from ~/.shiftlight/config.json. */
    public static AppConfig load() {
        return load(Path.of(System.getProperty("user.home"), ".shiftlight", "config.json"));
    }

    public static AppConfig load(Path file) {
        JsonObject data = new JsonObject();
        if (Files.exists(file)) {
            try {
                JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                if (parsed.isJsonObject()) {
                    data = parsed.getAsJsonObject();
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("Ignoring unreadable settings file " + file + ": " + e.getMessage());
            }
        }
        return new AppConfig(file, data);
    }

    /** The folder last used to open or save a file, or null if none is known or it no longer exists. */
    public File lastDirectory() {
        File dir = path(LAST_DIRECTORY);
        return dir != null && dir.isDirectory() ? dir : null;
    }

    /**
     * The file last opened or saved, to open again at start, or null if none is known. The file may
     * since have been moved or deleted: the caller finds out when loading it.
     */
    public File lastFile() {
        return path(LAST_FILE);
    }

    /** Remembers the folder and writes the settings file. */
    public void setLastDirectory(File dir) {
        if (dir != null && put(LAST_DIRECTORY, dir)) {
            save();
        }
    }

    /** Remembers the file and its folder, and writes the settings file. */
    public void setLastFile(File f) {
        if (f == null) {
            return;
        }
        File abs = f.getAbsoluteFile();
        boolean changed = put(LAST_FILE, abs);
        changed |= abs.getParentFile() != null && put(LAST_DIRECTORY, abs.getParentFile());
        if (changed) {
            save();
        }
    }

    private File path(String key) {
        JsonElement value = data.get(key);
        if (value == null || !value.isJsonPrimitive() || value.getAsString().isEmpty()) {
            return null;
        }
        return new File(value.getAsString());
    }

    /** Stores the absolute path under key; returns false if it was already stored. */
    private boolean put(String key, File f) {
        String path = f.getAbsolutePath();
        JsonElement old = data.get(key);
        if (old != null && old.isJsonPrimitive() && path.equals(old.getAsString())) {
            return false;
        }
        data.addProperty(key, path);
        return true;
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            // Write to a temporary file first so a crash never leaves a half-written settings file.
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(data) + "\n", StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            System.err.println("Could not save settings to " + file + ": " + e.getMessage());
        }
    }
}
