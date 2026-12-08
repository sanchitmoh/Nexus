package com.nexus.stream.anomaly;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZScoreCalculatorTest {

    @Test
    void calculatesZScoreAgainstRollingBaseline() {
        RollingBaseline baseline = RollingBaseline.empty()
                .add(10.0d)
                .add(10.0d)
                .add(10.0d)
                .add(20.0d);

        double zScore = ZScoreCalculator.zScore(30.0d, baseline);

        assertThat(zScore).isGreaterThan(2.0d);
    }

    @Test
    void returnsZeroWhenBaselineHasNoVariance() {
        RollingBaseline baseline = RollingBaseline.empty()
                .add(10.0d)
                .add(10.0d);

        assertThat(ZScoreCalculator.zScore(20.0d, baseline)).isZero();
    }
}
