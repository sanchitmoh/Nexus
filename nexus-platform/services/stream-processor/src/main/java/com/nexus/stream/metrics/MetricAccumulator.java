package com.nexus.stream.metrics;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public final class MetricAccumulator implements Serializable {

    private long count;
    private double sum;
    private double max = Double.NEGATIVE_INFINITY;
    private final List<Double> values = new ArrayList<>();

    public void add(double value) {
        count++;
        sum += value;
        max = Math.max(max, value);
        values.add(value);
    }

    public long count() {
        return count;
    }

    public double sum() {
        return sum;
    }

    public double max() {
        return count == 0 ? 0.0d : max;
    }

    public List<Double> values() {
        return List.copyOf(values);
    }

    public void merge(MetricAccumulator other) {
        count += other.count;
        sum += other.sum;
        max = Math.max(max, other.max);
        values.addAll(other.values);
    }
}
