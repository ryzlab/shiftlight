package se.ryz.shiftlight;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigTest {

    @Test
    void remembersLastDirectoryBetweenRuns(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve(".shiftlight/config.json");
        Path patterns = Files.createDirectory(tmp.resolve("patterns"));

        AppConfig first = AppConfig.load(file);
        assertNull(first.lastDirectory());
        first.setLastDirectory(patterns.toFile());
        assertTrue(Files.exists(file), "settings folder and file are created");

        assertEquals(patterns.toFile().getAbsoluteFile(), AppConfig.load(file).lastDirectory());
    }

    @Test
    void ignoresFolderThatNoLongerExists(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("config.json");
        Files.writeString(file, "{\"lastDirectory\":\"" + tmp.resolve("gone").toString().replace("\\", "\\\\") + "\"}");
        assertNull(AppConfig.load(file).lastDirectory());
    }

    @Test
    void unreadableFileMeansDefaults(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("config.json");
        Files.writeString(file, "not json {");
        AppConfig config = AppConfig.load(file);
        assertNull(config.lastDirectory());
        config.setLastDirectory(tmp.toFile());   // overwrites the broken file
        assertEquals(tmp.toFile().getAbsoluteFile(), AppConfig.load(file).lastDirectory());
    }

    @Test
    void keepsUnknownSettings(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("config.json");
        Files.writeString(file, "{\"futureSetting\":42}");
        AppConfig.load(file).setLastDirectory(new File(tmp.toString()));
        String saved = Files.readString(file);
        assertTrue(saved.contains("\"futureSetting\": 42"), saved);
        assertTrue(saved.contains("lastDirectory"), saved);
    }
}
