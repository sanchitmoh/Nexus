package com.nexus.shared.model;

import java.util.Objects;

public record TenantRoutingKey(
        String tenantId,
        TelemetrySignal signal,
        String routeKey
) {
    public TenantRoutingKey {
        tenantId = normalize(tenantId);
        signal = Objects.requireNonNull(signal, "signal");
        routeKey = normalize(routeKey);
    }

    public String asStableString() {
        return tenantId + "|" + signal.name() + "|" + routeKey;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
