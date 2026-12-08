package com.nexus.stream.logs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

public final class RedisPatternLibraryLoader implements PatternLibraryLoader {

    private final String redisHost;
    private final int redisPort;
    private final String redisKey;
    private final List<LogPattern> fallbackPatterns;

    public RedisPatternLibraryLoader(String redisHost, int redisPort, String redisKey, List<LogPattern> fallbackPatterns) {
        this.redisHost = redisHost;
        this.redisPort = redisPort;
        this.redisKey = redisKey;
        this.fallbackPatterns = fallbackPatterns == null ? List.of() : List.copyOf(fallbackPatterns);
    }

    @Override
    public List<LogPattern> load() {
        ObjectMapper mapper = new ObjectMapper();
        try (JedisPool pool = new JedisPool(redisHost, redisPort);
             Jedis jedis = pool.getResource()) {
            String json = jedis.get(redisKey);
            if (json == null || json.isBlank()) {
                return fallbackPatterns;
            }
            return mapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ignored) {
            return fallbackPatterns;
        }
    }
}
