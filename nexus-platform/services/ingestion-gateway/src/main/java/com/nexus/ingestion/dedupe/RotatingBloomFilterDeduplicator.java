package com.nexus.ingestion.dedupe;

import com.google.common.hash.BloomFilter;
import com.google.common.hash.Funnels;
import com.nexus.ingestion.config.NexusIngestionProperties;
import com.nexus.shared.model.TelemetryEvent;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import redis.clients.jedis.JedisPooled;

@Slf4j
@Component
public class RotatingBloomFilterDeduplicator {

    private final NexusIngestionProperties properties;
    private final JedisPooled jedisPooled;

    private final AtomicReference<BloomFilter<CharSequence>> currentFilter;
    private final AtomicReference<BloomFilter<CharSequence>> previousFilter;
    private final AtomicLong currentCount = new AtomicLong();
    private final AtomicLong previousCount = new AtomicLong();
    private final AtomicReference<Instant> nextRotation;

    public RotatingBloomFilterDeduplicator(
            NexusIngestionProperties properties,
            JedisPooled jedisPooled,
            MeterRegistry meterRegistry
    ) {
        this.properties = properties;
        this.jedisPooled = jedisPooled;
        this.currentFilter = new AtomicReference<>(createFilter());
        this.previousFilter = new AtomicReference<>(createFilter());
        this.nextRotation = new AtomicReference<>(Instant.now().plus(properties.getBloom().getRotationInterval()));

        Gauge.builder("nexus.bloom.current.approximate_count", this, service -> service.currentFilter.get().approximateElementCount())
                .register(meterRegistry);
        Gauge.builder("nexus.bloom.previous.approximate_count", this, service -> service.previousFilter.get().approximateElementCount())
                .register(meterRegistry);
        Gauge.builder("nexus.bloom.current.count", currentCount, AtomicLong::doubleValue).register(meterRegistry);
        Gauge.builder("nexus.bloom.previous.count", previousCount, AtomicLong::doubleValue).register(meterRegistry);
    }

    public boolean isDuplicate(TelemetryEvent event) {
        return isDuplicate(event.fingerprint());
    }

    public synchronized boolean isDuplicate(String fingerprint) {
        rotateIfDue();

        if (currentFilter.get().mightContain(fingerprint) || previousFilter.get().mightContain(fingerprint)) {
            return true;
        }

        currentFilter.get().put(fingerprint);
        currentCount.incrementAndGet();
        return false;
    }

    @Scheduled(fixedDelayString = "PT1M")
    public void rotateOnSchedule() {
        rotateIfDue();
    }

    private void rotateIfDue() {
        Instant now = Instant.now();

        if (!now.isAfter(nextRotation.get())) {
            return;
        }

        synchronized (this) {
            if (!now.isAfter(nextRotation.get())) {
                return;
            }

            previousFilter.set(currentFilter.get());
            previousCount.set(currentCount.getAndSet(0));
            currentFilter.set(createFilter());
            nextRotation.set(now.plus(properties.getBloom().getRotationInterval()));

            try {
                jedisPooled.set(properties.getBloom().getRotationRedisKey(), Long.toString(now.toEpochMilli()));
            } catch (RuntimeException exception) {
                log.debug("Unable to persist bloom rotation timestamp to Redis", exception);
            }

            log.info("Rotated bloom filters; next rotation scheduled for {}", nextRotation.get());
        }
    }

    private BloomFilter<CharSequence> createFilter() {
        return BloomFilter.create(
                Funnels.stringFunnel(StandardCharsets.UTF_8),
                properties.getBloom().getExpectedInsertions(),
                properties.getBloom().getFpp()
        );
    }
}
