package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import java.util.Arrays;
import java.util.Collection;
import java.util.Objects;

/** Descriptive statistics only; a learned range is not a safety threshold. */
public final class RobustStatistics {
    public record Summary(int validCount, int missingCount, Double minimum, Double maximum,
                          Double median, Double medianAbsoluteDeviation) {}

    public Summary summarize(Collection<Double> samples) {
        double[] values = samples.stream().filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).filter(Double::isFinite).sorted().toArray();
        int missing = samples.size() - values.length;
        if (values.length == 0) {
            return new Summary(0, missing, null, null, null, null);
        }
        double median = median(values);
        double[] deviations = Arrays.stream(values).map(v -> Math.abs(v - median)).sorted().toArray();
        double mad = median(deviations);
        return new Summary(values.length, missing, values[0], values[values.length - 1],
                median, Double.isFinite(mad) ? mad : null);
    }

    private double median(double[] sorted) {
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle]
                : sorted[middle - 1] / 2.0 + sorted[middle] / 2.0;
    }
}
