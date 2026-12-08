package com.nexus.ingestion.rate;

import com.nexus.ingestion.config.NexusIngestionProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import redis.clients.jedis.JedisPooled;

@Slf4j
@Component
@RequiredArgsConstructor
public class RedisLuaRateLimiter {

    private static final String TOKEN_BUCKET_SCRIPT = """
            local tokens_key = KEYS[1]
            local timestamp_key = KEYS[2]
            local capacity = tonumber(ARGV[1])
            local refill_rate = tonumber(ARGV[2])
            local now_ms = tonumber(ARGV[3])
            local requested = tonumber(ARGV[4])
            local ttl_ms = tonumber(ARGV[5])

            local tokens = tonumber(redis.call("GET", tokens_key))
            if tokens == nil then
                tokens = capacity
            end

            local last_refill = tonumber(redis.call("GET", timestamp_key))
            if last_refill == nil then
                last_refill = now_ms
            end

            local elapsed_ms = math.max(0, now_ms - last_refill)
            local replenished = math.min(capacity, tokens + (elapsed_ms / 1000.0) * refill_rate)
            local allowed = replenished >= requested
            local remaining = replenished

            if allowed then
                remaining = replenished - requested
            end

            redis.call("SET", tokens_key, remaining, "PX", ttl_ms)
            redis.call("SET", timestamp_key, now_ms, "PX", ttl_ms)

            if allowed then
                return 1
            end
            return 0
            """;

    private final JedisPooled jedisPooled;
    private final NexusIngestionProperties properties;

    public boolean tryAcquire(String tenantId, int permits) {
        int refillRate = properties.getRateLimit().getOverrides()
                .getOrDefault(tenantId, properties.getRateLimit().getDefaultRps());
        int capacity = refillRate * properties.getRateLimit().getBurstMultiplier();

        Object result = jedisPooled.eval(
                TOKEN_BUCKET_SCRIPT,
                List.of(key(tenantId, "tokens"), key(tenantId, "ts")),
                List.of(
                        Integer.toString(capacity),
                        Integer.toString(refillRate),
                        Long.toString(System.currentTimeMillis()),
                        Integer.toString(permits),
                        Long.toString(properties.getRateLimit().getKeyTtl().toMillis())
                )
        );

        boolean allowed = result instanceof Number number && number.longValue() == 1L;

        if (!allowed && log.isDebugEnabled()) {
            log.debug("Rate limit exceeded for tenant {}", tenantId);
        }

        return allowed;
    }

    private String key(String tenantId, String suffix) {
        return "ingestion:ratelimit:" + tenantId + ":" + suffix;
    }
}
