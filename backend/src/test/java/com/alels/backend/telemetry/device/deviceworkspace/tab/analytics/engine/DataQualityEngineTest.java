package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DataQualityEngineTest {
    private final DataQualityEngine engine = new DataQualityEngine();
    private final Instant start = Instant.parse("2026-01-01T00:00:00Z");

    @Test void countsOnlyObservedEvidence() {
        var result = engine.summarize(List.of(
                sample(40, 42, 2.0), sample(0, 0, 1.0), sample(0, 1, 1.0),
                sample(0, 2, 3.0), sample(10, 30, null)),
                Duration.ofSeconds(15), Duration.ofSeconds(5));
        assertEquals(5, result.observed());
        assertEquals(1, result.invalidValues());
        assertEquals(2, result.duplicateTimestamps());
        assertEquals(1, result.conflictingTimestamps());
        assertEquals(1, result.gaps());
        assertEquals(1, result.lateReceipts());
        assertEquals(0, result.futureVehicleTimes());
    }

    @Test void flagsFutureVehicleTimestampAndRejectsInvalidPolicy() {
        assertEquals(1, engine.summarize(List.of(sample(10, 0, 1.0)),
                Duration.ofSeconds(5), Duration.ZERO).futureVehicleTimes());
        assertThrows(IllegalArgumentException.class, () -> engine.summarize(List.of(), Duration.ZERO, Duration.ZERO));
    }

    private DataQualityEngine.Sample sample(long vehicleSeconds, long receiptSeconds, Double value) {
        return new DataQualityEngine.Sample(start.plusSeconds(vehicleSeconds), start.plusSeconds(receiptSeconds), value);
    }
}
