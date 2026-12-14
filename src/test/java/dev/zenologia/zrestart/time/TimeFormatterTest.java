package dev.zenologia.zrestart.time;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.zenologia.zrestart.config.RestartConfig;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeFormatterTest {
    @ParameterizedTest
    @CsvSource({
        "3600, true, false, true, true, false, 60 minutes",
        "3661, true, true, false, true, false, '1 hour, 61 seconds'",
        "5, true, true, true, false, false, less than 1 minute",
        "5, true, true, false, false, true, less than 1h",
        "3600, false, false, false, false, true, 3600s",
        "90061, true, true, true, true, false, '1 day, 1 hour, 1 minute, 1 second'",
        "0, true, true, true, false, false, 0 seconds"
    })
    void formatsVisibleUnits(long seconds, boolean days, boolean hours, boolean minutes, boolean showSeconds, boolean compact, String expected) {
        RestartConfig.TimeFormat format = new RestartConfig.TimeFormat(days, hours, minutes, showSeconds, compact);
        RestartConfig config = new RestartConfig(null, null, null, new RestartConfig.Formatting(true, true, "", format), null);
        YamlConfiguration messages = YamlConfiguration.loadConfiguration(
            new InputStreamReader(getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)
        );
        TimeFormatter formatter = new TimeFormatter(() -> config, messages::getString);

        assertEquals(expected, formatter.format(Duration.ofSeconds(seconds)));
    }
}
