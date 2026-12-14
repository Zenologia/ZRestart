package dev.zenologia.zrestart.countdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.zenologia.zrestart.internal.RestartEventPublisher;
import dev.zenologia.zrestart.schedule.NextRestart;
import dev.zenologia.zrestart.schedule.ScheduleDay;
import dev.zenologia.zrestart.schedule.ScheduleEntry;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CountdownManagerTest {
    @Test
    void roundsFractionalAndVeryLongCountdownsWithoutOverflow() {
        Instant now = Instant.parse("2026-05-15T12:00:00Z");
        Duration duration = Duration.ofSeconds(10_000_000_000_000_000L);
        CountdownState state = new CountdownState(CountdownType.MANUAL, now.plus(duration), duration, "", null);

        assertEquals(duration.getSeconds(), state.remainingSecondsCeil(now));
        assertEquals(1L, state.remainingSecondsCeil(state.target().minusNanos(1)));
        assertEquals(0L, state.remainingSecondsCeil(state.target()));
        assertEquals(0L, state.remainingSecondsCeil(state.target().plusNanos(1)));
    }

    @Test
    void rejectsInvalidTargetsWithoutCancellingOrDelayingTheCurrentCountdown() {
        RecordingPublisher publisher = new RecordingPublisher();
        CountdownManager manager = newManager(publisher, state -> true, state -> Optional.empty());
        manager.startManual(Duration.ofMinutes(10), "First");
        Instant target = manager.activeState().orElseThrow().target();

        for (long seconds : List.of(10_000_000_000_000_000L, Long.MAX_VALUE)) {
            assertFalse(manager.startManual(Duration.ofSeconds(seconds), "Invalid"));
            assertFalse(manager.delay(Duration.ofSeconds(seconds)));
            assertEquals(target, manager.activeState().orElseThrow().target());
        }
        assertEquals(List.of("started:First"), publisher.events);
    }

    @Test
    void manualReplacementPublishesCancellationBeforeNewStart() {
        RecordingPublisher publisher = new RecordingPublisher();
        CountdownManager manager = newManager(publisher, state -> true, state -> Optional.empty());

        manager.startManual(Duration.ofMinutes(10), "First");
        manager.startManual(Duration.ofMinutes(5), "Second");

        assertEquals(List.of("started:First", "cancelled:First", "started:Second"), publisher.events);
        assertEquals("Second", manager.activeState().orElseThrow().reason());
    }

    @Test
    void scheduledReplacementPublishesCancellationBeforeNewStart() {
        RecordingPublisher publisher = new RecordingPublisher();
        CountdownManager manager = newManager(publisher, state -> true, state -> Optional.empty());

        manager.startScheduled(nextRestart("Old scheduled", Instant.now().plus(Duration.ofMinutes(10))));
        assertTrue(manager.cancelActive().isPresent());
        manager.startScheduled(nextRestart("New scheduled", Instant.now().plus(Duration.ofMinutes(20))));

        assertEquals(List.of("started:Old scheduled", "cancelled:Old scheduled", "started:New scheduled"), publisher.events);
        assertEquals("New scheduled", manager.activeState().orElseThrow().reason());
    }

    @Test
    void updatesProjectionBeforeCancellationAndStartsReplacementAfterwards() {
        RecordingPublisher publisher = new RecordingPublisher();
        CountdownManager manager = newManager(publisher, state -> true, state -> {
            publisher.events.add("projection:Second");
            return Optional.of(nextRestart("Second", Instant.now().plusSeconds(120)));
        });
        manager.startScheduled(nextRestart("First", Instant.now().plusSeconds(60)));

        manager.stopAndReschedule();

        assertEquals(List.of("started:First", "projection:Second", "cancelled:First", "started:Second"), publisher.events);
    }

    @Test
    void abortedExecutionAllowsHandlerToStartNextScheduledCountdown() {
        RecordingPublisher publisher = new RecordingPublisher();
        List<String> aborts = new ArrayList<>();
        CountdownManager manager = newManager(
            publisher,
            state -> false,
            state -> {
                aborts.add(state.reason());
                return Optional.of(nextRestart("Next scheduled", Instant.now().plus(Duration.ofMinutes(30))));
            }
        );

        manager.startScheduled(nextRestart("Expired scheduled", Instant.now().minus(Duration.ofSeconds(1))));
        manager.tick();

        assertEquals(List.of("Expired scheduled"), aborts);
        assertEquals("Next scheduled", manager.activeState().orElseThrow().reason());
        assertEquals(List.of("started:Expired scheduled", "cancelled:Expired scheduled", "started:Next scheduled"), publisher.events);
    }

    private static CountdownManager newManager(
        RecordingPublisher publisher,
        java.util.function.Function<CountdownState, Boolean> restartExecutor,
        java.util.function.Function<CountdownState, Optional<NextRestart>> nextAfterCancellation
    ) {
        return new CountdownManager(null, new WarningDispatcher(), restartExecutor, publisher, nextAfterCancellation);
    }

    private static NextRestart nextRestart(String reason, Instant instant) {
        ScheduleEntry entry = new ScheduleEntry(ScheduleDay.DAILY, 5, 0, reason, "Daily;05;00;" + reason);
        return new NextRestart(entry, instant.atZone(ZoneOffset.UTC), List.of());
    }

    private static final class RecordingPublisher implements RestartEventPublisher {
        private final List<String> events = new ArrayList<>();

        @Override
        public void countdownStarted(CountdownState state) {
            this.events.add("started:" + state.reason());
        }

        @Override
        public void countdownCancelled(CountdownState state) {
            this.events.add("cancelled:" + state.reason());
        }

        @Override
        public void restartExecuting(CountdownState state) {
            this.events.add("executing:" + state.reason());
        }
    }
}
