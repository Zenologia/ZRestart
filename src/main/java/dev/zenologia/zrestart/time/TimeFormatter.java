package dev.zenologia.zrestart.time;

import dev.zenologia.zrestart.config.RestartConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TimeFormatter {
    private final Supplier<RestartConfig> configSupplier;
    private final Function<String, String> messages;

    public TimeFormatter(Supplier<RestartConfig> configSupplier, Function<String, String> messages) {
        this.configSupplier = configSupplier;
        this.messages = messages;
    }

    public String format(Duration duration) {
        RestartConfig.TimeFormat format = this.configSupplier.get().formatting().timeFormat();
        long remaining = Math.max(0L, duration.toSeconds());
        if (duration.isPositive() && duration.getNano() > 0 && remaining < Long.MAX_VALUE) {
            remaining++;
        }

        List<String> parts = new ArrayList<>();
        String smallestUnit = null;
        if (format.includeDays()) {
            add(parts, remaining / 86_400L, "day", format.compact());
            remaining %= 86_400L;
            smallestUnit = "day";
        }
        if (format.includeHours()) {
            add(parts, remaining / 3_600L, "hour", format.compact());
            remaining %= 3_600L;
            smallestUnit = "hour";
        }
        if (format.includeMinutes()) {
            add(parts, remaining / 60L, "minute", format.compact());
            remaining %= 60L;
            smallestUnit = "minute";
        }
        if (format.includeSeconds() || smallestUnit == null) {
            add(parts, remaining, "second", format.compact());
        } else if (parts.isEmpty() && remaining > 0L) {
            return this.messages.apply("duration.less-than").replace("{duration}", label(1L, smallestUnit, format.compact()));
        }

        return parts.isEmpty() ? label(0L, "second", format.compact()) : String.join(format.compact() ? " " : ", ", parts);
    }

    private void add(List<String> parts, long value, String unit, boolean compact) {
        if (value > 0L) {
            parts.add(label(value, unit, compact));
        }
    }

    private String label(long value, String unit, boolean compact) {
        String form = compact ? "compact" : (value == 1 ? "singular" : "plural");
        String suffix = this.messages.apply("duration.units." + unit + "." + form);
        return value + (compact ? "" : " ") + suffix;
    }
}
