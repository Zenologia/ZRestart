package dev.zenologia.zrestart.countdown;

import dev.zenologia.zrestart.ZRestartPlugin;
import dev.zenologia.zrestart.internal.RestartEventPublisher;
import dev.zenologia.zrestart.schedule.NextRestart;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

public final class CountdownManager {
    private static final Instant LAST_TARGET = Instant.ofEpochMilli(Long.MAX_VALUE);

    private final ZRestartPlugin plugin;
    private final WarningDispatcher warningDispatcher;
    private final Function<CountdownState, Boolean> restartExecutor;
    private final RestartEventPublisher eventPublisher;
    private final Function<CountdownState, Optional<NextRestart>> nextAfterCancellation;
    private BukkitTask task;
    private CountdownState activeState;

    public CountdownManager(
        ZRestartPlugin plugin,
        WarningDispatcher warningDispatcher,
        Function<CountdownState, Boolean> restartExecutor,
        RestartEventPublisher eventPublisher,
        Function<CountdownState, Optional<NextRestart>> nextAfterCancellation
    ) {
        this.plugin = plugin;
        this.warningDispatcher = warningDispatcher;
        this.restartExecutor = restartExecutor;
        this.eventPublisher = eventPublisher;
        this.nextAfterCancellation = nextAfterCancellation;
    }

    public void startTicker() {
        if (this.task != null) {
            this.task.cancel();
        }
        this.task = Bukkit.getScheduler().runTaskTimer(this.plugin, this::tick, 20L, 20L);
    }

    public void stopTicker() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
        clear();
    }

    public void startScheduled(NextRestart nextRestart) {
        Instant now = Instant.now();
        Duration total = Duration.between(now, nextRestart.instant());
        this.activeState = new CountdownState(
            CountdownType.SCHEDULED,
            nextRestart.instant(),
            total,
            nextRestart.entry().reason(),
            nextRestart.entry()
        );
        this.warningDispatcher.clear();
        this.eventPublisher.countdownStarted(this.activeState);
    }

    public boolean startManual(Duration duration, String reason) {
        Instant now = Instant.now();
        if (duration.compareTo(Duration.between(now, LAST_TARGET)) > 0) {
            return false;
        }
        Instant target = now.plus(duration);
        CountdownState replaced = this.activeState;
        if (replaced != null && !replaced.executing()) {
            this.warningDispatcher.clear();
            this.eventPublisher.countdownCancelled(replaced);
        }

        this.activeState = new CountdownState(
            CountdownType.MANUAL,
            target,
            duration,
            reason,
            null
        );
        this.warningDispatcher.clear();
        this.eventPublisher.countdownStarted(this.activeState);
        return true;
    }

    public boolean delay(Duration duration) {
        if (this.activeState == null || this.activeState.executing()) {
            return false;
        }
        if (duration.compareTo(Duration.between(this.activeState.target(), LAST_TARGET)) > 0) {
            return false;
        }
        Instant now = Instant.now();
        this.activeState.delay(duration, now);
        this.warningDispatcher.resetAfterDelay(this.activeState, this.activeState.remainingSecondsCeil(now));
        return true;
    }

    public Optional<CountdownState> cancelActive() {
        return cancelActive(false);
    }

    public Optional<CountdownState> stopAndReschedule() {
        return cancelActive(true);
    }

    private Optional<CountdownState> cancelActive(boolean reschedule) {
        if (this.activeState == null || this.activeState.executing()) {
            return Optional.empty();
        }
        CountdownState cancelled = this.activeState;
        this.activeState = null;
        this.warningDispatcher.clear();
        if (reschedule) {
            rescheduleCancelled(cancelled);
        } else {
            this.eventPublisher.countdownCancelled(cancelled);
        }
        return Optional.of(cancelled);
    }

    private void rescheduleCancelled(CountdownState cancelled) {
        Optional<NextRestart> next = this.nextAfterCancellation.apply(cancelled);
        this.eventPublisher.countdownCancelled(cancelled);
        if (this.activeState == null) {
            next.ifPresent(this::startScheduled);
        }
    }

    public Optional<CountdownState> activeState() {
        return Optional.ofNullable(this.activeState);
    }

    public boolean manualActive() {
        return this.activeState != null && this.activeState.type() == CountdownType.MANUAL;
    }

    public void reapplyWarningThresholds() {
        if (this.activeState != null) {
            long remaining = this.activeState.remainingSecondsCeil(Instant.now());
            this.warningDispatcher.resetAfterDelay(this.activeState, remaining);
        }
    }

    public void clear() {
        this.activeState = null;
        this.warningDispatcher.clear();
    }

    void tick() {
        CountdownState state = this.activeState;
        if (state == null) {
            return;
        }

        Instant now = Instant.now();
        Duration remaining = state.remaining(now);
        if (remaining.compareTo(Duration.ZERO) <= 0) {
            state.markExecuting();
            this.warningDispatcher.clear();
            this.activeState = null;
            boolean restartStarted = Boolean.TRUE.equals(this.restartExecutor.apply(state));
            if (!restartStarted) {
                rescheduleCancelled(state);
            }
            return;
        }

        long remainingSeconds = state.remainingSecondsCeil(now);
        this.warningDispatcher.dispatchDue(state, remainingSeconds);
        this.warningDispatcher.tick(state, Duration.ofSeconds(remainingSeconds));
    }
}
