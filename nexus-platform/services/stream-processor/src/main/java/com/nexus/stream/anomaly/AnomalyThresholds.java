package com.nexus.stream.anomaly;

import java.io.Serializable;
import java.util.Map;

public final class AnomalyThresholds implements Serializable {

    private final double defaultSigma;
    private final Map<String, Double> perMetricSigma;

    public AnomalyThresholds(double defaultSigma, Map<String, Double> perMetricSigma) {
        this.defaultSigma = defaultSigma;
        this.perMetricSigma = perMetricSigma == null ? Map.of() : Map.copyOf(perMetricSigma);
    }

    public static AnomalyThresholds defaults() {
        return new AnomalyThresholds(3.0d, Map.of(
                "span.duration", 3.0d,
                "span.error", 2.0d
        ));
    }

    public boolean anomalous(String metricName, double zScore) {
        return Math.abs(zScore) >= perMetricSigma.getOrDefault(metricName, defaultSigma);
    }

    public double threshold(String metricName) {
        return perMetricSigma.getOrDefault(metricName, defaultSigma);
    }
}
