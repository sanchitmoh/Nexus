package com.nexus.chwriter.kafka;

import com.nexus.chwriter.sink.ClickHouseLogWriter;
import com.nexus.chwriter.sink.ClickHouseMetricWriter;
import com.nexus.chwriter.sink.ClickHouseTraceWriter;
import com.nexus.shared.model.TelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.LogTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.MetricTelemetryEvent;
import com.nexus.shared.model.TelemetryEvent.SpanTelemetryEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Batch-consumes each raw topic, decodes in-app, and lands the batch in ClickHouse.
 * A whole-batch insert is attempted first; if it fails, rows are retried individually so
 * one poison record is isolated to the DLQ instead of failing the batch. Offsets are only
 * acknowledged after this completes — at-least-once delivery, no data loss.
 */
@Component
public class RawTelemetryConsumer {

    private final TelemetryDecoder decoder;
    private final ClickHouseTraceWriter traceWriter;
    private final ClickHouseMetricWriter metricWriter;
    private final ClickHouseLogWriter logWriter;
    private final ChWriterDlqPublisher dlq;

    public RawTelemetryConsumer(
            TelemetryDecoder decoder,
            ClickHouseTraceWriter traceWriter,
            ClickHouseMetricWriter metricWriter,
            ClickHouseLogWriter logWriter,
            ChWriterDlqPublisher dlq) {
        this.decoder = decoder;
        this.traceWriter = traceWriter;
        this.metricWriter = metricWriter;
        this.logWriter = logWriter;
        this.dlq = dlq;
    }

    @KafkaListener(
            topics = "${nexus.kafka.topics.raw-traces:raw.traces}",
            containerFactory = "telemetryBatchFactory")
    public void traces(List<ConsumerRecord<byte[], byte[]>> records, Acknowledgment ack) {
        consume(records, SpanTelemetryEvent.class, traceWriter::write, ack);
    }

    @KafkaListener(
            topics = "${nexus.kafka.topics.raw-metrics:raw.metrics}",
            containerFactory = "telemetryBatchFactory")
    public void metrics(List<ConsumerRecord<byte[], byte[]>> records, Acknowledgment ack) {
        consume(records, MetricTelemetryEvent.class, metricWriter::write, ack);
    }

    @KafkaListener(
            topics = "${nexus.kafka.topics.raw-logs:raw.logs}",
            containerFactory = "telemetryBatchFactory")
    public void logs(List<ConsumerRecord<byte[], byte[]>> records, Acknowledgment ack) {
        consume(records, LogTelemetryEvent.class, logWriter::write, ack);
    }

    private <T extends TelemetryEvent> void consume(
            List<ConsumerRecord<byte[], byte[]>> records,
            Class<T> type,
            Consumer<List<T>> writer,
            Acknowledgment ack) {
        List<T> batch = new ArrayList<>(records.size());
        for (ConsumerRecord<byte[], byte[]> record : records) {
            TelemetryEvent event;
            try {
                event = decoder.decode(record.topic(), record.value());
            } catch (RuntimeException decodeFailure) {
                dlq.publishDecodeFailure(
                        record.topic(), record.partition(), record.offset(), record.value(), decodeFailure.getMessage());
                continue;
            }
            if (type.isInstance(event)) {
                batch.add(type.cast(event));
            } else {
                dlq.publishDecodeFailure(record.topic(), record.partition(), record.offset(), record.value(),
                        "unexpected signal " + event.signal() + " on topic " + record.topic());
            }
        }
        if (!batch.isEmpty()) {
            writeWithRowIsolation(batch, writer, records.get(0).topic());
        }
        ack.acknowledge();
    }

    private <T extends TelemetryEvent> void writeWithRowIsolation(
            List<T> batch, Consumer<List<T>> writer, String sourceTopic) {
        try {
            writer.accept(batch);
        } catch (RuntimeException batchFailure) {
            for (T event : batch) {
                try {
                    writer.accept(List.of(event));
                } catch (RuntimeException rowFailure) {
                    dlq.publishInsertFailure(sourceTopic, event, rowFailure.getMessage());
                }
            }
        }
    }
}
