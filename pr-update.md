## 🔧 Updated Fix: PostgreSQL-Native JSON Canonicalization

### Problem with Previous Approach
Jackson ObjectMapper with `ORDER_MAP_ENTRIES_BY_KEYS` still didn't match PostgreSQL's exact JSONB formatting - PostgreSQL adds spaces after colons while Jackson doesn't by default.

### New Solution (commit 4e3b90c)
Let PostgreSQL do the canonicalization itself:
```java
String canonicalPayload = jdbc.queryForObject(
    "SELECT ?::jsonb::text", String.class, event.payload());
String payloadHash = Hashing.sha256Hex(canonicalPayload);
```

This guarantees perfect format matching because:
1. During `append()`: PostgreSQL converts JSON → JSONB → text (canonical form) → we hash it
2. During `verify()`: PostgreSQL returns JSONB as text (same canonical form) → we hash it
3. Both operations hash the **exact same string** ✅

### Additional Changes
- ✅ **Production workflow**: Now skips on PRs (staging environment only)
- ✅ **Production workflow**: Only runs on main/develop/tags or manual dispatch
- 📦 Updated `.gitleaksignore` to exclude GitHub Actions workflow secret references

### Status
- ⏳ Workflows running with PostgreSQL canonicalization fix (commit 4e3b90c)
- 🎯 Testing if this resolves the AuditLedgerIT failures
- 📋 Remaining: k6 E2E tests, Schema Registry, notification-service containerization
