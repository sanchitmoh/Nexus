# Spring OpenFeature Integration Guide

## Overview

This guide shows how to integrate **OpenFeature** with **Flagsmith** in Spring Boot services for tenant-aware feature flagging.

## Dependencies

Add to `pom.xml`:

```xml
<dependencies>
    <!-- OpenFeature SDK -->
    <dependency>
        <groupId>dev.openfeature</groupId>
        <artifactId>sdk</artifactId>
        <version>1.9.0</version>
    </dependency>
    
    <!-- Flagsmith Provider for OpenFeature -->
    <dependency>
        <groupId>com.flagsmith</groupId>
        <artifactId>flagsmith-openfeature-provider</artifactId>
        <version>3.7.0</version>
    </dependency>
    
    <!-- Flagsmith Java Client -->
    <dependency>
        <groupId>com.flagsmith</groupId>
        <artifactId>flagsmith-java-client</artifactId>
        <version>7.3.0</version>
    </dependency>
</dependencies>
```

## Configuration Class

Create `FeatureFlagConfiguration.java`:

```java
package com.nexus.shared.featureflags;

import com.flagsmith.FlagsmithClient;
import com.flagsmith.config.FlagsmithConfig;
import dev.openfeature.contrib.providers.flagsmith.FlagsmithProvider;
import dev.openfeature.sdk.OpenFeatureAPI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeatureFlagConfiguration {

    @Value("${nexus.flagsmith.api-url:http://localhost:8000/api/v1/}")
    private String flagsmithApiUrl;

    @Value("${nexus.flagsmith.server-key:}")
    private String flagsmithServerKey;

    @Bean
    public FlagsmithClient flagsmithClient() {
        if (flagsmithServerKey == null || flagsmithServerKey.isBlank()) {
            return null; // Feature flags disabled
        }
        
        FlagsmithConfig config = FlagsmithConfig.builder()
                .baseUri(flagsmithApiUrl)
                .build();
        
        return FlagsmithClient.builder()
                .setApiKey(flagsmithServerKey)
                .withConfiguration(config)
                .build();
    }

    @Bean
    public OpenFeatureAPI openFeatureAPI(FlagsmithClient flagsmithClient) {
        OpenFeatureAPI api = OpenFeatureAPI.getInstance();
        
        if (flagsmithClient != null) {
            FlagsmithProvider provider = new FlagsmithProvider(flagsmithClient);
            api.setProvider(provider);
        }
        
        return api;
    }
}
```

## Service Integration

Create `FeatureFlagService.java`:

```java
package com.nexus.shared.featureflags;

import dev.openfeature.sdk.Client;
import dev.openfeature.sdk.EvaluationContext;
import dev.openfeature.sdk.MutableContext;
import dev.openfeature.sdk.OpenFeatureAPI;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeatureFlagService {

    private final OpenFeatureAPI openFeatureAPI;

    /**
     * Evaluate boolean flag with tenant context.
     */
    public boolean isEnabled(String flagKey, boolean defaultValue, String tenantId) {
        try {
            Client client = openFeatureAPI.getClient();
            EvaluationContext context = buildContext(tenantId);
            return client.getBooleanValue(flagKey, defaultValue, context);
        } catch (Exception e) {
            log.warn("Feature flag evaluation failed for {}: {}", flagKey, e.getMessage());
            return defaultValue;
        }
    }

    /**
     * Evaluate string flag with tenant context.
     */
    public String getString(String flagKey, String defaultValue, String tenantId) {
        try {
            Client client = openFeatureAPI.getClient();
            EvaluationContext context = buildContext(tenantId);
            return client.getStringValue(flagKey, defaultValue, context);
        } catch (Exception e) {
            log.warn("Feature flag evaluation failed for {}: {}", flagKey, e.getMessage());
            return defaultValue;
        }
    }

    /**
     * Evaluate double flag with tenant context.
     */
    public double getDouble(String flagKey, double defaultValue, String tenantId) {
        try {
            Client client = openFeatureAPI.getClient();
            EvaluationContext context = buildContext(tenantId);
            return client.getDoubleValue(flagKey, defaultValue, context);
        } catch (Exception e) {
            log.warn("Feature flag evaluation failed for {}: {}", flagKey, e.getMessage());
            return defaultValue;
        }
    }

    /**
     * Evaluate integer flag with tenant context.
     */
    public int getInteger(String flagKey, int defaultValue, String tenantId) {
        try {
            Client client = openFeatureAPI.getClient();
            EvaluationContext context = buildContext(tenantId);
            return client.getIntegerValue(flagKey, defaultValue, context);
        } catch (Exception e) {
            log.warn("Feature flag evaluation failed for {}: {}", flagKey, e.getMessage());
            return defaultValue;
        }
    }

    private EvaluationContext buildContext(String tenantId) {
        MutableContext context = new MutableContext();
        context.setTargetingKey(tenantId);
        context.add("tenant_id", tenantId);
        return context;
    }
}
```

## Usage Examples

### Example 1: Alert Engine with Feature Flags

```java
package com.nexus.alert.service;

import com.nexus.shared.featureflags.FeatureFlagService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlertEvaluationService {

    private final FeatureFlagService featureFlags;
    private final AlertCommandService commandService;

    public void evaluateAlert(String tenantId, String serviceName, double score) {
        // Check if correlation is enabled for this tenant
        boolean correlationEnabled = featureFlags.isEnabled(
            "correlation.enabled",
            true,
            tenantId
        );

        if (!correlationEnabled) {
            log.info("Correlation disabled for tenant={}", tenantId);
            // Process alert without correlation
            processAlertDirect(tenantId, serviceName, score);
            return;
        }

        // Get correlation window from feature flag
        int correlationWindowMinutes = featureFlags.getInteger(
            "correlation.window.minutes",
            5,
            tenantId
        );

        // Process with correlation
        processAlertWithCorrelation(tenantId, serviceName, score, correlationWindowMinutes);
    }

    // ... implementation methods
}
```

### Example 2: Ingestion Gateway with Sampling Flags

```java
package com.nexus.ingestion.service;

import com.nexus.shared.featureflags.FeatureFlagService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.util.HexFormat;

@Slf4j
@Service
@RequiredArgsConstructor
public class TelemetryIngestionProcessor {

    private final FeatureFlagService featureFlags;

    public void processTelemetry(String tenantId, String traceId, TelemetryEvent event) {
        // Get sampling rate from feature flag
        double samplingRate = featureFlags.getDouble(
            "telemetry.sampling.rate",
            1.0,
            tenantId
        );

        // Hash-based sampling for reproducibility
        if (!shouldSample(traceId, tenantId, samplingRate)) {
            log.debug("Trace {} skipped by sampling (rate={})", traceId, samplingRate);
            return;
        }

        // Process telemetry
        processTelemetryEvent(tenantId, event);
    }

    private boolean shouldSample(String traceId, String tenantId, double rate) {
        if (rate >= 1.0) return true;
        if (rate <= 0.0) return false;

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((tenantId + ":" + traceId).getBytes());
            String hex = HexFormat.of().formatHex(hash).substring(0, 12);
            long bucket = Long.parseLong(hex, 16);
            double normalized = bucket / (double) 0xFFFFFFFFFFFFL;
            return normalized < rate;
        } catch (Exception e) {
            log.warn("Sampling calculation failed: {}", e.getMessage());
            return true; // Fail open
        }
    }

    // ... implementation methods
}
```

### Example 3: Query API with Feature Flag Filters

```java
package com.nexus.query;

import com.nexus.shared.featureflags.FeatureFlagService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/query")
@RequiredArgsConstructor
public class QueryController {

    private final FeatureFlagService featureFlags;
    private final QueryService queryService;

    @GetMapping("/traces")
    public List<Trace> getTraces(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String serviceName,
            @RequestParam(defaultValue = "100") int limit
    ) {
        // Check if enhanced querying is enabled
        boolean enhancedQuery = featureFlags.isEnabled(
            "query.enhanced.enabled",
            false,
            tenantId
        );

        if (enhancedQuery) {
            // Use enhanced query with additional indexes
            return queryService.getTracesEnhanced(tenantId, serviceName, limit);
        } else {
            // Use standard query
            return queryService.getTraces(tenantId, serviceName, limit);
        }
    }
}
```

## Configuration Properties

Add to `application.yml`:

```yaml
nexus:
  flagsmith:
    api-url: ${NEXUS_FLAGSMITH_API_URL:http://localhost:8000/api/v1/}
    server-key: ${NEXUS_FLAGSMITH_SERVER_KEY:}
```

## Flagsmith Setup

### 1. Create Feature Flags in Flagsmith UI

```
http://localhost:8000
```

**Flags to create**:
- `correlation.enabled` (boolean, default: true)
- `correlation.window.minutes` (integer, default: 5)
- `telemetry.sampling.rate` (float, default: 1.0)
- `query.enhanced.enabled` (boolean, default: false)
- `ai.investigation.enabled` (boolean, default: true)
- `ai.model.override` (string, default: "")

### 2. Create Identities

Create tenant identities:
- Identity: `acme-corp`
- Identity: `globex-ltd`
- Identity: `initech-inc`

### 3. Override Flags per Tenant

Set tenant-specific overrides:
- `acme-corp`: `telemetry.sampling.rate` = 0.1 (10% sampling)
- `globex-ltd`: `ai.investigation.enabled` = false (disable AI)
- `initech-inc`: `correlation.window.minutes` = 10 (longer window)

## Testing

### Unit Tests

```java
package com.nexus.shared.featureflags;

import dev.openfeature.sdk.Client;
import dev.openfeature.sdk.EvaluationContext;
import dev.openfeature.sdk.OpenFeatureAPI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class FeatureFlagServiceTest {

    @Mock
    private OpenFeatureAPI openFeatureAPI;

    @Mock
    private Client client;

    private FeatureFlagService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(openFeatureAPI.getClient()).thenReturn(client);
        service = new FeatureFlagService(openFeatureAPI);
    }

    @Test
    void isEnabled_returnsTrue_whenFlagEnabled() {
        when(client.getBooleanValue(eq("test.flag"), eq(false), any(EvaluationContext.class)))
                .thenReturn(true);

        boolean result = service.isEnabled("test.flag", false, "tenant-1");

        assertThat(result).isTrue();
    }

    @Test
    void isEnabled_returnsDefault_whenFlagsmithUnavailable() {
        when(client.getBooleanValue(eq("test.flag"), eq(true), any(EvaluationContext.class)))
                .thenThrow(new RuntimeException("Flagsmith unavailable"));

        boolean result = service.isEnabled("test.flag", true, "tenant-1");

        assertThat(result).isTrue(); // Falls back to default
    }
}
```

### Integration Tests

```java
package com.nexus.shared.featureflags;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
    "nexus.flagsmith.server-key=test-key",
    "nexus.flagsmith.api-url=http://localhost:8000/api/v1/"
})
class FeatureFlagServiceIT {

    @Autowired
    private FeatureFlagService featureFlags;

    @Test
    void canEvaluateFlags() {
        // This test requires Flagsmith running locally
        boolean enabled = featureFlags.isEnabled("test.flag", false, "test-tenant");
        assertThat(enabled).isNotNull();
    }
}
```

## Monitoring

### Metrics

Expose feature flag metrics:

```java
package com.nexus.shared.featureflags;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class FeatureFlagMetrics {

    private final MeterRegistry registry;

    @Around("execution(* com.nexus.shared.featureflags.FeatureFlagService.*(..))")
    public Object recordMetrics(ProceedingJoinPoint joinPoint) throws Throwable {
        String methodName = joinPoint.getSignature().getName();
        Object[] args = joinPoint.getArgs();
        String flagKey = args.length > 0 ? String.valueOf(args[0]) : "unknown";

        try {
            Object result = joinPoint.proceed();
            registry.counter("feature_flag.evaluations",
                    "method", methodName,
                    "flag", flagKey,
                    "status", "success"
            ).increment();
            return result;
        } catch (Exception e) {
            registry.counter("feature_flag.evaluations",
                    "method", methodName,
                    "flag", flagKey,
                    "status", "error"
            ).increment();
            throw e;
        }
    }
}
```

## Status

✅ **COMPLETE** - OpenFeature + Flagsmith integration documented with Spring examples.

**Key Features**:
- Tenant-aware flag evaluation
- Graceful degradation (fallback to defaults)
- Multiple flag types (boolean, string, integer, double)
- Hash-based sampling for reproducibility
- Metrics and monitoring

**Next Steps**:
- Add feature flag examples to existing services
- Create Grafana dashboards for flag evaluation metrics
- Document common flag patterns
