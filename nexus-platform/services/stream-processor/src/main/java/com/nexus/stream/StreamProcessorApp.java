package com.nexus.stream;

import com.nexus.stream.anomaly.AnomalyScoringJob;
import com.nexus.stream.config.StreamProcessorConfig;
import com.nexus.stream.kafka.NexusKafka;
import com.nexus.stream.kafka.RawTelemetryRecord;
import com.nexus.stream.logs.LogPatternMatchingJob;
import com.nexus.stream.metrics.MetricAggregationJob;
import org.apache.flink.api.common.restartstrategy.RestartStrategies;
import org.apache.flink.contrib.streaming.state.EmbeddedRocksDBStateBackend;
import org.apache.flink.streaming.api.CheckpointingMode;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.CheckpointConfig;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.api.common.time.Time;

public final class StreamProcessorApp {

    private StreamProcessorApp() {
    }

    public static void main(String[] args) throws Exception {
        StreamProcessorConfig config = StreamProcessorConfig.fromEnvironment();
        StreamExecutionEnvironment environment = StreamExecutionEnvironment.getExecutionEnvironment();
        configureCheckpointing(environment, config);

        String jobSelector = args.length == 0 ? "all" : args[0].trim().toLowerCase();
        if ("all".equals(jobSelector) || "metrics".equals(jobSelector)) {
            DataStream<RawTelemetryRecord> metrics = NexusKafka.source(
                    environment,
                    config,
                    config.rawMetricsTopic(),
                    "stream-processor-metric-aggregation"
            );
            MetricAggregationJob.build(metrics, config);
        }
        if ("all".equals(jobSelector) || "anomaly".equals(jobSelector)) {
            DataStream<RawTelemetryRecord> traces = NexusKafka.source(
                    environment,
                    config,
                    config.rawTracesTopic(),
                    "stream-processor-anomaly-scoring"
            );
            AnomalyScoringJob.build(traces, config);
        }
        if ("all".equals(jobSelector) || "logs".equals(jobSelector)) {
            DataStream<RawTelemetryRecord> logs = NexusKafka.source(
                    environment,
                    config,
                    config.rawLogsTopic(),
                    "stream-processor-log-pattern-matching"
            );
            LogPatternMatchingJob.build(logs, config);
        }

        environment.execute("nexus-stream-processor-" + jobSelector);
    }

    private static void configureCheckpointing(StreamExecutionEnvironment environment, StreamProcessorConfig config) {
        environment.setStateBackend(new EmbeddedRocksDBStateBackend(true));
        environment.enableCheckpointing(config.checkpointInterval().toMillis(), CheckpointingMode.EXACTLY_ONCE);
        environment.setRestartStrategy(RestartStrategies.fixedDelayRestart(3, Time.seconds(30)));

        CheckpointConfig checkpointConfig = environment.getCheckpointConfig();
        checkpointConfig.setCheckpointStorage(config.checkpointStorageUri());
        checkpointConfig.setCheckpointTimeout(config.checkpointTimeout().toMillis());
        checkpointConfig.setMinPauseBetweenCheckpoints(30_000L);
        checkpointConfig.setMaxConcurrentCheckpoints(1);
        checkpointConfig.enableExternalizedCheckpoints(CheckpointConfig.ExternalizedCheckpointCleanup.RETAIN_ON_CANCELLATION);
    }
}
