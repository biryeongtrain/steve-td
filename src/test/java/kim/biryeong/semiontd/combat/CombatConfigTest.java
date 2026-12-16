package kim.biryeong.semiontd.combat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import kim.biryeong.semiontd.config.SemionConfigLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatConfigTest {
    private static final Logger LOG = LoggerFactory.getLogger(CombatConfigTest.class);
    @TempDir Path directory;

    @Test
    void createsSafeDefaultAndReadsUpdatedModeAtNextStart() throws IOException {
        Path file = directory.resolve("combat_engine.json");
        assertEquals("java", SemionConfigLoader.loadCombatMode(directory, LOG));
        assertTrue(Files.isRegularFile(file));
        for (String mode : new String[]{"shadow", "native", "java"}) {
            String json = "{\"mode\": \" " + mode.toUpperCase(java.util.Locale.ROOT) + " \"}";
            Files.writeString(file, json);
            assertEquals(mode, SemionConfigLoader.loadCombatMode(directory, LOG));
            assertEquals(json, Files.readString(file));
        }
    }

    @Test
    void badConfigLeavesOriginalFileAndUsesJava() throws IOException {
        Path file = directory.resolve("combat_engine.json");
        for (String json : new String[]{"", "{", "null", "{}", "{\"mode\":null}",
                "{\"mode\":\"direct\"}", "{\"mode\":[]}"}) {
            Files.writeString(file, json);
            assertEquals("java", SemionConfigLoader.loadCombatMode(directory, LOG));
            assertEquals(json, Files.readString(file));
        }
    }

    @Test
    void libraryUsesServerDirectoryAndPlatformNameUnlessExplicitlyOverridden() {
        Path root = directory.resolve("한글 서버");
        Path lib = root.resolve("combat").resolve(System.mapLibraryName("semion_combat"));
        assertEquals(lib, CombatRuntime.libraryPath(root, null));
        Path custom = directory.resolve("explicit").resolve(lib.getFileName());
        assertEquals(custom, CombatRuntime.libraryPath(root, custom.toString()));
    }

    @Test
    @EnabledIfSystemProperty(named = "semion.combat.mode", matches = "native|shadow")
    void commandLineModeAndLibraryStillOverrideConfig() {
        try {
            CombatRuntime.start("java", directory);
            assertTrue(CombatRuntime.enabled());
            assertEquals(System.getProperty("semion.combat.mode"), CombatRuntime.metrics().mode());
        } finally {
            CombatRuntime.stop();
        }
    }
}
