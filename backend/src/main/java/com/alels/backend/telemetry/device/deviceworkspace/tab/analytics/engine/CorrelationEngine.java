package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Timestamp aligned Pearson correlation. A coefficient is descriptive, never a causal claim. */
public final class CorrelationEngine {
    public record Sample(Instant time, Double value) {
        public Sample { Objects.requireNonNull(time); }
    }
    public record Result(int pairedCount, Double coefficient) {}

    /** Pairs each left sample with the nearest unused right sample inside the tolerance. */
    public Result pearson(List<Sample> left, List<Sample> right, Duration tolerance) {
        Objects.requireNonNull(left);
        Objects.requireNonNull(right);
        Objects.requireNonNull(tolerance);
        if (tolerance.isNegative()) throw new IllegalArgumentException("Negative tolerance");
        var a = valid(left);
        var b = valid(right);
        var pairs = new ArrayList<double[]>();
        int cursor = 0;
        for (Sample sample : a) {
            while (cursor < b.size() && b.get(cursor).time().isBefore(sample.time().minus(tolerance))) cursor++;
            int best = -1;
            Duration distance = null;
            for (int i = cursor; i < b.size() && !b.get(i).time().isAfter(sample.time().plus(tolerance)); i++) {
                Duration candidate = Duration.between(sample.time(), b.get(i).time()).abs();
                if (distance == null || candidate.compareTo(distance) < 0) {
                    best = i;
                    distance = candidate;
                }
            }
            if (best >= 0) {
                pairs.add(new double[]{sample.value(), b.get(best).value()});
                cursor = best + 1;
            }
        }
        if (pairs.size() < 3) return new Result(pairs.size(), null);
        double meanA = pairs.stream().mapToDouble(p -> p[0]).average().orElseThrow();
        double meanB = pairs.stream().mapToDouble(p -> p[1]).average().orElseThrow();
        double covariance = 0, varianceA = 0, varianceB = 0;
        for (double[] pair : pairs) {
            double x = pair[0] - meanA, y = pair[1] - meanB;
            covariance += x * y;
            varianceA += x * x;
            varianceB += y * y;
        }
        double denominator = Math.sqrt(varianceA) * Math.sqrt(varianceB);
        return new Result(pairs.size(), denominator == 0 ? null : covariance / denominator);
    }

    private List<Sample> valid(List<Sample> samples) {
        return samples.stream().filter(s -> s.value() != null && Double.isFinite(s.value()))
                .sorted(Comparator.comparing(Sample::time)).toList();
    }
}
