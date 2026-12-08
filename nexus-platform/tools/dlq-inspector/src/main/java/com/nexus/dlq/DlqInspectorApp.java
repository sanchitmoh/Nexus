package com.nexus.dlq;

import com.google.protobuf.util.JsonFormat;
import com.nexus.proto.dlq.v1.DlqEnvelopeRecord;
import com.nexus.proto.ingestion.v1.TelemetryRecord;
import com.nexus.shared.kafka.TenantRoutingKeySerializer;
import com.nexus.shared.model.TelemetrySignal;
import com.nexus.shared.model.TenantRoutingKey;
import io.confluent.kafka.serializers.AbstractKafkaSchemaSerDeConfig;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializerConfig;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufSerializer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParentCommand;

@Command(
        name = "dlq-inspector",
        mixinStandardHelpOptions = true,
        description = "Inspect, replay, and audit dead-letter telemetry records",
        subcommands = {
                DlqInspectorApp.ListCommand.class,
                DlqInspectorApp.InspectCommand.class,
                DlqInspectorApp.ReplayCommand.class,
                DlqInspectorApp.DiscardCommand.class
        }
)
public final class DlqInspectorApp implements Runnable {

    @Option(names = "--bootstrap-servers", defaultValue = "localhost:9092", description = "Kafka bootstrap servers")
    private String bootstrapServers;

    @Option(names = "--schema-registry-url", defaultValue = "http://localhost:8081", description = "Schema Registry base URL")
    private String schemaRegistryUrl;

    @Option(names = "--topic", defaultValue = "raw.traces.dlq", description = "DLQ topic to inspect")
    private String topic;

    @Option(names = "--max-scan-records", defaultValue = "500", description = "Maximum number of records to scan per command")
    private int maxScanRecords;

    public static void main(String[] args) {
        int exitCode = new CommandLine(new DlqInspectorApp()).execute(args);
        System.exit(exitCode);
    }

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }

    private KafkaConsumer<String, DlqEnvelopeRecord> newConsumer() {
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "dlq-inspector-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaProtobufDeserializer.class);
        properties.put(AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG, schemaRegistryUrl);
        properties.put(
                KafkaProtobufDeserializerConfig.SPECIFIC_PROTOBUF_VALUE_TYPE,
                DlqEnvelopeRecord.class.getName()
        );

        return new KafkaConsumer<>(properties);
    }

    private KafkaProducer<TenantRoutingKey, TelemetryRecord> newReplayProducer() {
        Properties properties = new Properties();
        properties.put("bootstrap.servers", bootstrapServers);
        properties.put("acks", "all");
        properties.put("retries", "3");
        properties.put(AbstractKafkaSchemaSerDeConfig.SCHEMA_REGISTRY_URL_CONFIG, schemaRegistryUrl);

        return new KafkaProducer<>(
                properties,
                new TenantRoutingKeySerializer(),
                new KafkaProtobufSerializer<>()
        );
    }

    private List<ConsumerRecord<String, DlqEnvelopeRecord>> readRecords(int limit) {
        List<ConsumerRecord<String, DlqEnvelopeRecord>> results = new ArrayList<>();

        try (KafkaConsumer<String, DlqEnvelopeRecord> consumer = newConsumer()) {
            consumer.subscribe(List.of(topic));

            for (int attempt = 0; attempt < 10 && consumer.assignment().isEmpty(); attempt++) {
                consumer.poll(Duration.ofMillis(250));
            }

            if (consumer.assignment().isEmpty()) {
                return results;
            }

            consumer.seekToBeginning(consumer.assignment());

            while (results.size() < limit) {
                var polled = consumer.poll(Duration.ofMillis(250));
                if (polled.isEmpty()) {
                    break;
                }
                for (ConsumerRecord<String, DlqEnvelopeRecord> record : polled) {
                    results.add(record);
                    if (results.size() >= limit) {
                        break;
                    }
                }
            }
        }

        return results;
    }

    private Optional<ConsumerRecord<String, DlqEnvelopeRecord>> findRecordByOffset(long offset) {
        return readRecords(maxScanRecords).stream()
                .filter(record -> record.offset() == offset)
                .findFirst();
    }

    private static TelemetrySignal signalOf(DlqEnvelopeRecord record) {
        if (!record.hasOriginalEvent()) {
            return TelemetrySignal.LOG;
        }
        return switch (record.getOriginalEvent().getSignalCase()) {
            case SPAN -> TelemetrySignal.TRACE;
            case METRIC -> TelemetrySignal.METRIC;
            case LOG, SIGNAL_NOT_SET -> TelemetrySignal.LOG;
        };
    }

    private static TenantRoutingKey routingKeyOf(DlqEnvelopeRecord record) {
        return new TenantRoutingKey(
                record.getTenant().getTenantId(),
                signalOf(record),
                record.getMetadata().getRouteKey()
        );
    }

    @Command(name = "list", description = "List DLQ records")
    static final class ListCommand implements Callable<Integer> {

        @ParentCommand
        private DlqInspectorApp parent;

        @Option(names = "--limit", defaultValue = "20", description = "Maximum records to display")
        private int limit;

        @Override
        public Integer call() {
            List<ConsumerRecord<String, DlqEnvelopeRecord>> records = parent.readRecords(limit);

            if (records.isEmpty()) {
                System.out.println("No DLQ records found.");
                return 0;
            }

            for (ConsumerRecord<String, DlqEnvelopeRecord> record : records) {
                DlqEnvelopeRecord value = record.value();
                System.out.printf(
                        "offset=%d partition=%d tenant=%s signal=%s error=%s sourceTopic=%s%n",
                        record.offset(),
                        record.partition(),
                        value.getTenant().getTenantId(),
                        signalOf(value),
                        value.getErrorCode(),
                        value.getSourceTopic()
                );
            }

            return 0;
        }
    }

    @Command(name = "inspect", description = "Inspect a DLQ record by offset")
    static final class InspectCommand implements Callable<Integer> {

        @ParentCommand
        private DlqInspectorApp parent;

        @Option(names = "--offset", required = true, description = "Kafka offset to inspect")
        private long offset;

        @Override
        public Integer call() throws Exception {
            Optional<ConsumerRecord<String, DlqEnvelopeRecord>> maybeRecord = parent.findRecordByOffset(offset);
            if (maybeRecord.isEmpty()) {
                System.err.printf("No DLQ record found at offset %d%n", offset);
                return 1;
            }

            String json = JsonFormat.printer()
                    .includingDefaultValueFields()
                    .preservingProtoFieldNames()
                    .print(maybeRecord.get().value());

            System.out.println(json);
            return 0;
        }
    }

    @Command(name = "replay", description = "Replay a DLQ record to its original topic")
    static final class ReplayCommand implements Callable<Integer> {

        @ParentCommand
        private DlqInspectorApp parent;

        @Option(names = "--offset", required = true, description = "Kafka offset to replay")
        private long offset;

        @Option(names = "--target-topic", description = "Override the original source topic")
        private String targetTopic;

        @Override
        public Integer call() throws ExecutionException, InterruptedException {
            Optional<ConsumerRecord<String, DlqEnvelopeRecord>> maybeRecord = parent.findRecordByOffset(offset);
            if (maybeRecord.isEmpty()) {
                System.err.printf("No DLQ record found at offset %d%n", offset);
                return 1;
            }

            DlqEnvelopeRecord record = maybeRecord.get().value();
            if (!record.hasOriginalEvent()) {
                System.err.printf("DLQ record at offset %d does not contain an original event payload%n", offset);
                return 1;
            }

            String destinationTopic = targetTopic == null || targetTopic.isBlank()
                    ? record.getSourceTopic()
                    : targetTopic.trim();

            try (KafkaProducer<TenantRoutingKey, TelemetryRecord> producer = parent.newReplayProducer()) {
                producer.send(new ProducerRecord<>(
                        destinationTopic,
                        routingKeyOf(record),
                        record.getOriginalEvent()
                )).get();
            }

            System.out.printf(
                    "Replayed offset=%d to topic=%s at %s%n",
                    offset,
                    destinationTopic,
                    Instant.now()
            );
            return 0;
        }
    }

    @Command(name = "discard", description = "Emit an operator audit line for a discarded DLQ record")
    static final class DiscardCommand implements Callable<Integer> {

        @ParentCommand
        private DlqInspectorApp parent;

        @Option(names = "--offset", required = true, description = "Kafka offset to discard")
        private long offset;

        @Option(names = "--actor", defaultValue = "operator", description = "Actor performing the discard")
        private String actor;

        @Option(names = "--reason", defaultValue = "manual discard", description = "Discard reason")
        private String reason;

        @Override
        public Integer call() {
            Optional<ConsumerRecord<String, DlqEnvelopeRecord>> maybeRecord = parent.findRecordByOffset(offset);
            if (maybeRecord.isEmpty()) {
                System.err.printf("No DLQ record found at offset %d%n", offset);
                return 1;
            }

            DlqEnvelopeRecord record = maybeRecord.get().value();
            System.out.printf(
                    "{\"timestamp\":\"%s\",\"action\":\"discard\",\"actor\":\"%s\",\"topic\":\"%s\",\"offset\":%d,\"tenant\":\"%s\",\"reason\":\"%s\"}%n",
                    Instant.now(),
                    actor,
                    parent.topic,
                    offset,
                    record.getTenant().getTenantId(),
                    reason.replace("\"", "'")
            );
            return 0;
        }
    }
}
