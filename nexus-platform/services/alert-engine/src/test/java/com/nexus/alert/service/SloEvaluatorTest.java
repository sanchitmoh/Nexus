package com.nexus.alert.service;

import java.time.Duration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SloEvaluatorTest {

    @Test
    void flagsSlowAndFastErrorBudgetBurnRates() {
        SloEvaluator.BurnRateEvaluation slowBurn = SloEvaluator.evaluate(980, 20, Duration.ofMinutes(5), 0.99d);
        SloEvaluator.BurnRateEvaluation fastBurn = SloEvaluator.evaluate(890, 110, Duration.ofMinutes(5), 0.99d);

        assertThat(slowBurn.pageOnSlowBurn()).isTrue();
        assertThat(slowBurn.pageOnFastBurn()).isFalse();
        assertThat(fastBurn.pageOnFastBurn()).isTrue();
    }
}
