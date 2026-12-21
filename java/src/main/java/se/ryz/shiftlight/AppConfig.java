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
 * {"lastDirectory": "/Users/me/shiftlight/patterns"}
 * </pre>
 *
 * A missing or unreadable file just means default settings; settings are never worth stopping the
 * application for. Keys this version does not know are kept when the file is written.
 */
public class AppConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String LAST_DIRECTORY = "lastDirectory";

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
        if (!data.has(LAST_DIRECTORY) || !data.get(LAST_DIRECTORY).isJsonPrimitive()) {
            return null;
        }
        File dir = new File(data.get(LAST_DIRECTORY).getAsString());
        return dir.isDirectory() ? dir : null;
    }

    /** Remembers the folder and writes the settings file. */
    public void setLastDirectory(File dir) {
        if (dir == null) {
            return;
        }
        String path = dir.getAbsolutePath();
        if (data.has(LAST_DIRECTORY) && path.equals(data.get(LAST_DIRECTORY).getAsString())) {
            return;
        }
        data.addProperty(LAST_DIRECTORY, path);
        save();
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
