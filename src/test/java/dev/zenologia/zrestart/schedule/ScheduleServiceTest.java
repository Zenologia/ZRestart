package dev.zenologia.zrestart.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.zenologia.zrestart.config.RestartConfig;
import dev.zenologia.zrestart.countdown.CountdownState;
import dev.zenologia.zrestart.countdown.CountdownType;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ScheduleServiceTest {
    private static final Instant NOW = Instant.parse("2026-05-01T03:00:00Z");
    private final ScheduleService service = new ScheduleService(new ScheduleParser(), new NextRestartCalculator(), null);
    private CountdownState scheduled;

    @BeforeEach
    void setUp() {
        this.service.reload(new RestartConfig(
            new RestartConfig.Settings("UTC", "UTC", ZoneOffset.UTC, false, false),
            new RestartConfig.Schedule(true, List.of("Daily;03;32", "Daily;04;32")),
            null, null, null
        ));
        NextRestart first = this.service.recalculate(NOW).orElseThrow();
        this.scheduled = new CountdownState(
            CountdownType.SCHEDULED, first.instant(), first.remainingFrom(NOW), "", first.entry()
        );
    }

    @Test
    void stoppingManualCountdownDoesNotUndoPreviousSkip() {
        NextRestart second = this.service.afterCancellation(NOW, this.scheduled).orElseThrow();
        CountdownState manual = new CountdownState(CountdownType.MANUAL, NOW.plusSeconds(60), Duration.ofMinutes(1), "", null);

        assertEquals(Instant.parse("2026-05-01T04:32:00Z"), second.instant());
        assertEquals(second, this.service.afterCancellation(NOW.plusSeconds(1), manual).orElseThrow());
    }

    @Test
    void cancellingDelayedRestartKeepsTheNextSlot() {
        this.scheduled.delay(Duration.ofHours(2), NOW);
        NextRestart next = this.service.afterCancellation(NOW, this.scheduled).orElseThrow();

        assertEquals(Instant.parse("2026-05-01T04:32:00Z"), next.instant());
    }

    @Test
    void stoppingManualCountdownRecalculatesIfCachedTimePassed() {
        CountdownState manual = new CountdownState(CountdownType.MANUAL, NOW.plusSeconds(7200), Duration.ofHours(2), "", null);
        NextRestart next = this.service.afterCancellation(NOW.plusSeconds(3600), manual).orElseThrow();

        assertEquals(Instant.parse("2026-05-01T04:32:00Z"), next.instant());
    }
}
