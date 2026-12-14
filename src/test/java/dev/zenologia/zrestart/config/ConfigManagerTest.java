package dev.zenologia.zrestart.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zenologia.zrestart.time.DurationParser;
import java.time.ZoneId;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigManagerTest {
    private final ConfigManager manager = new ConfigManager(null, new DurationParser(key -> key));

    @ParameterizedTest
    @ValueSource(strings = {"", "bad time zone", "Unknown/Region"})
    void invalidZoneUsesConfiguredFallback(String zone) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("settings.timezone", zone);
        yaml.set("settings.fallback-timezone", "Europe/Rome");

        ConfigLoadResult result = this.manager.buildSnapshot(yaml);

        assertTrue(result.successful());
        assertEquals(ZoneId.of("Europe/Rome"), result.config().settings().zoneId());
        assertEquals("console.invalid-timezone", result.warnings().getFirst().messagePath());
    }

    @Test
    void rejectsMalformedFallbackIfPrimaryIsInvalid() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("settings.timezone", "bad zone");
        yaml.set("settings.fallback-timezone", "");

        assertFalse(this.manager.buildSnapshot(yaml).successful());
    }
}
