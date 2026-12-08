package com.nexus.alert.service;

import java.time.Duration;

public final class SloEvaluator {

    // Burn-rate thresholds compare against exact multiples (2x, 10x of budget). The
    // error budget comes from 1.0 - targetAvailability, whose fp representation nudges
    // an on-the-nose ratio just under the integer; tolerate that so 2.0x still pages.
    private static final double BURN_RATE_EPSILON = 1e-9;

    private SloEvaluator() {
    }

    public static BurnRateEvaluation evaluate(long goodEvents, long badEvents, Duration window, double targetAvailability) {
        long totalEvents = goodEvents + badEvents;
        if (totalEvents <= 0L) {
            return new BurnRateEvaluation(0.0d, 0.0d, false, false);
        }

        double observedErrorRate = badEvents / (double) totalEvents;
        double errorBudget = Math.max(0.000_001d, 1.0d - targetAvailability);
        double burnRate = observedErrorRate / errorBudget;
        return new BurnRateEvaluation(
                observedErrorRate,
                burnRate,
                burnRate >= 2.0d - BURN_RATE_EPSILON,
                burnRate >= 10.0d - BURN_RATE_EPSILON
        );
    }

    public record BurnRateEvaluation(
            double observedErrorRate,
            double burnRate,
            boolean pageOnSlowBurn,
            boolean pageOnFastBurn
    ) {
    }
}
