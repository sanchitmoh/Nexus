package com.nexus.notify;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncidentConsumerTest {

    private final List<IncidentNotification> sent = new ArrayList<>();
    private final ObjectMapper mapper =
            new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final IncidentConsumer consumer = new IncidentConsumer(mapper, sent::add);

    private static final String JSON = """
            {"incidentId":"inc-1","tenantId":"t","primaryService":"checkout","maxScore":0.9,\
            "reason":"boom","alertIds":["a1"],"affectedServices":["checkout"],"openedAt":"2026-07-05T00:00:00Z"}""";

    @Test
    void deliversNewIncidentOnceAndIgnoresDuplicate() {
        assertThat(consumer.handle(JSON)).isTrue();
        assertThat(consumer.handle(JSON)).isFalse();
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).primaryService()).isEqualTo("checkout");
    }

    @Test
    void skipsUnparseablePayload() {
        assertThat(consumer.handle("not json")).isFalse();
        assertThat(sent).isEmpty();
    }
}
