package com.nexus.ingestion.dedupe;

import com.nexus.ingestion.config.NexusIngestionProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.JedisPooled;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RotatingBloomFilterDeduplicatorTest {

    @Test
    void marksRepeatFingerprintsAsDuplicates() {
        RotatingBloomFilterDeduplicator deduplicator = new RotatingBloomFilterDeduplicator(
                new NexusIngestionProperties(),
                mock(JedisPooled.class),
                new SimpleMeterRegistry()
        );

        assertThat(deduplicator.isDuplicate("tenant-a|TRACE|route|event-1")).isFalse();
        assertThat(deduplicator.isDuplicate("tenant-a|TRACE|route|event-1")).isTrue();
    }
}
