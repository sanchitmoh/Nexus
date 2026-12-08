package com.nexus.stream.anomaly;

public final class ZScoreCalculator {

    private ZScoreCalculator() {
    }

    public static double zScore(double value, RollingBaseline baseline) {
        if (baseline == null || baseline.count() < 2L) {
            return 0.0d;
        }
        double standardDeviation = baseline.standardDeviation();
        if (standardDeviation == 0.0d) {
            return 0.0d;
        }
        return (value - baseline.mean()) / standardDeviation;
    }
}
