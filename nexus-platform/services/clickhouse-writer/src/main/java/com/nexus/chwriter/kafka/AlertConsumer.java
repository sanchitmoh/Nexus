package com.nexus.chwriter.kafka;

import com.nexus.chwriter.model.AlertEventRecord;
import com.nexus.chwriter.sink.ClickHouseAlertWriter;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Batch-consumes alert events from the alert.events topic and writes them to ClickHouse.
 * Follows the same pattern as RawTelemetryConsumer with batch insert and row-level fallback.
 */
@Component
public class AlertConsumer {

    private final ClickHouseAlertWriter alertWriter;
    private final ChWriterDlqPublisher dlq;

    public AlertConsumer(ClickHouseAlertWriter alertWriter, ChWriterDlqPublisher dlq) {
        this.alertWriter = alertWriter;
        this.dlq = dlq;
    }

    @KafkaListener(
            topics = "${nexus.kafka.topics.alert-events:alert.events}",
            containerFactory = "alertBatchFactory")
    public void alerts(List<ConsumerRecord<String, AlertEventRecord>> records, Acknowledgment ack) {
        List<AlertEventRecord> batch = new ArrayList<>(records.size());
        for (ConsumerRecord<String, AlertEventRecord> record : records) {
            if (record.value() != null) {
                batch.add(record.value());
            } else {
                dlq.publishDecodeFailure(
                        record.topic(), record.partition(), record.offset(), null, "null alert event");
            }
        }
        if (!batch.isEmpty()) {
            writeWithRowIsolation(batch, records.get(0).topic());
        }
        ack.acknowledge();
    }

    private void writeWithRowIsolation(List<AlertEventRecord> batch, String sourceTopic) {
        try {
            alertWriter.write(batch);
        } catch (RuntimeException batchFailure) {
            for (AlertEventRecord alert : batch) {
                try {
                    alertWriter.write(List.of(alert));
                } catch (RuntimeException rowFailure) {
                    dlq.publishInsertFailure(sourceTopic, alert, rowFailure.getMessage());
                }
            }
        }
    }
}
