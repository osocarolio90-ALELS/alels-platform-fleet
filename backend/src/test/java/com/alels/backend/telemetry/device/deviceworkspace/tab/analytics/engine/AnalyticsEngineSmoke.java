package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/** Dependency-free smoke test; execute main explicitly. */
public final class AnalyticsEngineSmoke {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    public static void main(String[] args) {
        var engine = new ThresholdDurationEngine();
        var rule = new ThresholdDurationEngine.Rule(90, ThresholdDurationEngine.Direction.ABOVE,
                Duration.ofSeconds(10), Duration.ofSeconds(10));
        var events = engine.evaluate(List.of(sample(20, 80.0), sample(10, 95.0), sample(0, 95.0)), rule);
        check(events.size() == 1 && events.get(0).status() == ThresholdDurationEngine.Status.CLOSED);
        check(events.get(0).observedDuration().equals(Duration.ofSeconds(10)));
        check(engine.evaluate(List.of(sample(0, 95.0), sample(30, 95.0)), rule).isEmpty());
        events = engine.evaluate(List.of(sample(0, 95.0), sample(10, 95.0), sample(30, 95.0)), rule);
        check(events.size() == 1 && events.get(0).status() == ThresholdDurationEngine.Status.INCOMPLETE);
        check(engine.evaluate(List.of(sample(0, 95.0), sample(10, 95.0), sample(10, 80.0)), rule).isEmpty());
        check(engine.evaluate(List.of(sample(0, 90.0), sample(10, 90.0)), rule).isEmpty());
        events = engine.evaluate(List.of(sample(0, 95.0), sample(10, 95.0), sample(10, 95.0)), rule);
        check(events.size() == 1 && events.get(0).status() == ThresholdDurationEngine.Status.ACTIVE);
        var summary = new RobustStatistics().summarize(Arrays.asList(1.0, 2.0, 100.0, null, Double.NaN));
        check(summary.validCount() == 3 && summary.missingCount() == 2);
        check(summary.median() == 2.0 && summary.medianAbsoluteDeviation() == 1.0);
        check(new RobustStatistics().summarize(List.of()).median() == null);
        System.out.println("PASS: 9 assertions");
    }

    private static ThresholdDurationEngine.Sample sample(long seconds, Double value) {
        return new ThresholdDurationEngine.Sample(START.plusSeconds(seconds), value);
    }

    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("Analytics smoke assertion failed");
        }
    }
}
