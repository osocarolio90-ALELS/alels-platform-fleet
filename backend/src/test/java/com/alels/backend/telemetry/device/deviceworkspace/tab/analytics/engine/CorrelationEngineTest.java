package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CorrelationEngineTest {
    private final CorrelationEngine engine = new CorrelationEngine();
    private final Instant start = Instant.parse("2026-01-01T00:00:00Z");

    @Test void alignsByTimeAndRejectsUnmatchedValues() {
        var left = List.of(sample(0, 1.0), sample(10, 2.0), sample(20, 3.0), sample(30, 4.0));
        var right = List.of(sample(1, 2.0), sample(11, 4.0), sample(21, 6.0), sample(100, 999.0));
        var result = engine.pearson(left, right, Duration.ofSeconds(2));
        assertEquals(3, result.pairedCount());
        assertEquals(1.0, result.coefficient(), 0.000001);
    }

    @Test void refusesCoefficientsWithInsufficientOrConstantEvidence() {
        assertNull(engine.pearson(List.of(sample(0, 1.0)), List.of(sample(0, 2.0)), Duration.ZERO).coefficient());
        assertNull(engine.pearson(List.of(sample(0, 1.0), sample(1, 1.0), sample(2, 1.0)),
                List.of(sample(0, 2.0), sample(1, 3.0), sample(2, 4.0)), Duration.ZERO).coefficient());
    }

    @Test void skipsMissingAndNonFiniteValues() {
        var result = engine.pearson(List.of(sample(0, null), sample(1, Double.NaN), sample(2, 1.0)),
                List.of(sample(0, 3.0), sample(1, 4.0), sample(2, 5.0)), Duration.ZERO);
        assertEquals(1, result.pairedCount());
        assertNull(result.coefficient());
    }

    private CorrelationEngine.Sample sample(long seconds, Double value) {
        return new CorrelationEngine.Sample(start.plusSeconds(seconds), value);
    }
}
