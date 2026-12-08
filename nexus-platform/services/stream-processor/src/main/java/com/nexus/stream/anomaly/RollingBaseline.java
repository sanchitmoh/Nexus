package com.nexus.stream.anomaly;

import java.io.Serializable;

public record RollingBaseline(
        long count,
        double mean,
        double m2
) implements Serializable {

    public static RollingBaseline empty() {
        return new RollingBaseline(0L, 0.0d, 0.0d);
    }

    public RollingBaseline add(double value) {
        long nextCount = count + 1L;
        double delta = value - mean;
        double nextMean = mean + delta / nextCount;
        double deltaAfter = value - nextMean;
        return new RollingBaseline(nextCount, nextMean, m2 + delta * deltaAfter);
    }

    public double variance() {
        return count < 2L ? 0.0d : m2 / (count - 1L);
    }

    public double standardDeviation() {
        return Math.sqrt(variance());
    }
}
