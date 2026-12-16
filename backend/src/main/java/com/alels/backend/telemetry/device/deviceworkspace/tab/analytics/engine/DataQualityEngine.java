package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Describes observed telemetry quality. Sampling expectations are caller supplied. */
public final class DataQualityEngine {
    public record Sample(Instant vehicleTime, Instant receivedAt, Double value) {
        public Sample {
            Objects.requireNonNull(vehicleTime);
            Objects.requireNonNull(receivedAt);
        }
    }
    public record Summary(int observed, int invalidValues, int duplicateTimestamps, int conflictingTimestamps,
                          int gaps, int lateReceipts, int futureVehicleTimes) {}

    public Summary summarize(List<Sample> samples, Duration maximumExpectedGap, Duration maximumReceiptDelay) {
        Objects.requireNonNull(samples);
        if (maximumExpectedGap == null || maximumExpectedGap.isNegative() || maximumExpectedGap.isZero()
                || maximumReceiptDelay == null || maximumReceiptDelay.isNegative()) {
            throw new IllegalArgumentException("Invalid quality policy");
        }
        var ordered = samples.stream().sorted(Comparator.comparing(Sample::vehicleTime)).toList();
        int invalid = 0, duplicate = 0, conflicting = 0, gaps = 0, late = 0, future = 0;
        Instant previousTime = null;
        Double previousValue = null;
        for (Sample sample : ordered) {
            Double value = sample.value();
            if (value == null || !Double.isFinite(value)) invalid++;
            if (sample.vehicleTime().isAfter(sample.receivedAt())) future++;
            else if (Duration.between(sample.vehicleTime(), sample.receivedAt()).compareTo(maximumReceiptDelay) > 0) late++;
            if (previousTime != null) {
                Duration interval = Duration.between(previousTime, sample.vehicleTime());
                if (interval.isZero()) {
                    duplicate++;
                    if (!Objects.equals(previousValue, value)) conflicting++;
                } else if (interval.compareTo(maximumExpectedGap) > 0) gaps++;
            }
            previousTime = sample.vehicleTime();
            previousValue = value;
        }
        return new Summary(ordered.size(), invalid, duplicate, conflicting, gaps, late, future);
    }
}
