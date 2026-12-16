package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Pure event-time evaluation. Call separately for each authorized device and rule. */
public final class ThresholdDurationEngine {
    public enum Direction { ABOVE, BELOW }
    public enum Status { ACTIVE, CLOSED, INCOMPLETE }
    public record Sample(Instant time, Double value) {
        public Sample { Objects.requireNonNull(time); }
    }
    public record Rule(double threshold, Direction direction, Duration minimumDuration, Duration maximumGap) {
        public Rule {
            Objects.requireNonNull(direction);
            Objects.requireNonNull(minimumDuration);
            Objects.requireNonNull(maximumGap);
            if (!Double.isFinite(threshold) || minimumDuration.isNegative()
                    || maximumGap.isNegative() || maximumGap.isZero()) {
                throw new IllegalArgumentException("Invalid threshold rule");
            }
        }
    }
    public record Event(Instant start, Instant lastViolation, Instant normalAt,
                        Duration observedDuration, Status status) {}

    public List<Event> evaluate(List<Sample> samples, Rule rule) {
        Objects.requireNonNull(rule);
        var ordered = samples.stream().sorted(Comparator.comparing(Sample::time)).toList();
        var events = new ArrayList<Event>();
        Instant start = null;
        Instant last = null;
        for (int i = 0; i < ordered.size();) {
            Sample sample = ordered.get(i++);
            Double value = sample.value();
            // Conflicting observations at the same instant are missing evidence.
            while (i < ordered.size() && ordered.get(i).time().equals(sample.time())) {
                if (!Objects.equals(value, ordered.get(i).value())) {
                    value = null;
                }
                i++;
            }
            Instant time = sample.time();
            boolean valid = value != null && Double.isFinite(value);
            if (start != null && (!valid || Duration.between(last, time).compareTo(rule.maximumGap()) > 0)) {
                emit(events, rule, start, last, null, Status.INCOMPLETE);
                start = null;
                last = null;
            }
            if (!valid) {
                continue;
            }
            boolean violation = rule.direction() == Direction.ABOVE
                    ? value > rule.threshold() : value < rule.threshold();
            if (violation) {
                if (start == null) {
                    start = time;
                }
                last = time;
            } else if (start != null) {
                emit(events, rule, start, last, time, Status.CLOSED);
                start = null;
                last = null;
            }
        }
        if (start != null) {
            emit(events, rule, start, last, null, Status.ACTIVE);
        }
        return List.copyOf(events);
    }

    private void emit(List<Event> events, Rule rule, Instant start, Instant last,
                      Instant normalAt, Status status) {
        Duration observed = Duration.between(start, last);
        if (observed.compareTo(rule.minimumDuration()) >= 0) {
            events.add(new Event(start, last, normalAt, observed, status));
        }
    }
}
