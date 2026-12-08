# Alert Engine Security Fixes - Summary

**Date:** 2026-12-05  
**Task:** Fix critical security vulnerabilities and routing issues in Alert Engine service

## Critical Issues Fixed

### 1. ✅ Multi-Tenant Data Leak in `findAll()` Method
**Severity:** 🚨 CRITICAL  
**Issue:** The `IncidentStore.findAll()` method returned incidents across all tenants without tenant scoping, violating tenant isolation.

**Fix:**
- Removed `findAll()` method from `IncidentStore` interface
- Removed implementation from `InMemoryIncidentStore`
- Removed implementation from `PostgresIncidentStore`
- All incident queries now use `findByTenant(String tenantId)` exclusively

**Files Modified:**
- `src/main/java/com/nexus/alert/store/IncidentStore.java`
- `src/main/java/com/nexus/alert/store/InMemoryIncidentStore.java`
- `src/main/java/com/nexus/alert/store/PostgresIncidentStore.java`

---

### 2. ✅ Multi-Tenant Data Leak in `loadOpen()` Method
**Severity:** 🚨 CRITICAL  
**Issue:** The `AlertSnapshotStore.loadOpen()` method returned open alerts across all tenants without tenant filtering.

**Fix:**
- Updated `loadOpen()` signature to require `String tenantId` parameter
- Added tenant filtering in `PostgresAlertSnapshotStore` using WHERE clause
- Added tenant filtering in `InMemoryAlertSnapshotStore` using stream filter
- Returns empty list if tenantId is null or blank
- Added `loadAllOpenForSystemUse()` for internal correlation engine use (not exposed via API)

**Files Modified:**
- `src/main/java/com/nexus/alert/store/AlertSnapshotStore.java`
- `src/main/java/com/nexus/alert/store/PostgresAlertSnapshotStore.java`
- `src/main/java/com/nexus/alert/store/InMemoryAlertSnapshotStore.java`

---

### 3. ✅ Multi-Tenant Data Leak in Priority Queue
**Severity:** 🚨 CRITICAL  
**Issue:** The `AlertPriorityQueue.top()` method returned alerts across all tenants.

**Fix:**
- Updated `top()` signature to require `String tenantId` parameter
- Added tenant filtering to priority queue results
- Returns empty list if tenantId is null or blank

**Files Modified:**
- `src/main/java/com/nexus/alert/service/AlertPriorityQueue.java`

---

### 4. ✅ Missing Tenant Isolation in Query Service
**Severity:** 🚨 CRITICAL  
**Issue:** `AlertQueryService.openAlerts()` and `priorityQueue()` did not enforce tenant scoping.

**Fix:**
- Updated `openAlerts()` to require `String tenantId` parameter
- Updated `priorityQueue()` to require `String tenantId` parameter
- Added `allOpenAlertsForCorrelation()` for internal system use (not exposed via REST)

**Files Modified:**
- `src/main/java/com/nexus/alert/service/AlertQueryService.java`

---

### 5. ✅ Missing Tenant Headers in REST Endpoints
**Severity:** 🚨 CRITICAL  
**Issue:** `/v1/alerts/open` and `/v1/alerts/priority` endpoints did not require tenant identification.

**Fix:**
- Added `@RequestHeader("X-Tenant-Id") String tenantId` to `openAlerts()` endpoint
- Added `@RequestHeader("X-Tenant-Id") String tenantId` to `priorityAlerts()` endpoint
- All query endpoints now require mandatory `X-Tenant-Id` header

**Files Modified:**
- `src/main/java/com/nexus/alert/service/AlertQueryController.java`

---

### 6. ✅ URL Path Mismatch with Kong Gateway
**Severity:** ⚠️ HIGH  
**Issue:** Service used `/v1/` path prefix but Kong gateway expects `/api/v1/`, causing routing failures.

**Fix:**
- Added dual path support to all endpoints: `{"/v1/path", "/api/v1/path"}`
- `/api/v1/alerts/open` ← primary path (Kong-compatible)
- `/v1/alerts/open` ← legacy path (backward compatibility)
- Same for `/alerts/priority` and `/incidents` endpoints

**Files Modified:**
- `src/main/java/com/nexus/alert/service/AlertQueryController.java`

---

## Internal System Operations

### Correlation Engine Background Task
The `CorrelationPostProcessor` runs as a scheduled background task that processes alerts across all tenants for correlation analysis. This is an internal system operation, not a user-facing API.

**Solution:**
- Added `loadAllOpenForSystemUse()` method to `AlertSnapshotStore` for internal use
- Added `allOpenAlertsForCorrelation()` method to `AlertQueryService` for internal use
- These methods are NOT exposed via REST endpoints
- Correlation engine groups alerts by tenant internally before processing

**Files Modified:**
- `src/main/java/com/nexus/alert/correlation/CorrelationPostProcessor.java`

---

## Test Updates

All tests updated to reflect new tenant-scoped method signatures:

1. **AlertQueryControllerTest**
   - Added tests for `openAlerts` and `priorityAlerts` tenant header enforcement
   - Verified both `/v1/` and `/api/v1/` paths work
   - Tests confirm mandatory `X-Tenant-Id` header

2. **AlertStoreSeamTest**
   - Updated calls to `openAlerts()` to include tenant ID

3. **AlertEngineApplicationIT**
   - Updated integration tests for tenant-scoped queries

4. **PostgresAlertStoreIT**
   - Updated to use `findByTenant()` instead of `findAll()`
   - Updated to use `loadOpen(tenantId)` instead of `loadOpen()`

**Test Results:**
```
Tests run: 16, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

---

## API Documentation

Created comprehensive Postman collection (`.postman.json`) documenting:
- All endpoints with tenant isolation requirements
- Security tests verifying 400 Bad Request for missing `X-Tenant-Id` headers
- Dual path support (`/v1/` and `/api/v1/`)
- Expected response shapes
- Tenant isolation assertions in test scripts

**Files Created:**
- `c:\NexusObserver\nexus-platform\services\alert-engine\.postman.json`

---

## Security Verification Checklist

✅ No `findAll()` methods exist that leak cross-tenant data  
✅ All query methods require explicit tenant ID parameter  
✅ All REST endpoints enforce `X-Tenant-Id` header  
✅ Empty results returned for null/blank tenant IDs (fail-safe)  
✅ Internal system operations use separate methods not exposed via API  
✅ All unit tests pass with tenant isolation  
✅ Both `/v1/` and `/api/v1/` paths supported for Kong compatibility  
✅ Postman collection documents security requirements  

---

## Files Modified Summary

### Store Layer (7 files)
- `AlertSnapshotStore.java`
- `PostgresAlertSnapshotStore.java`
- `InMemoryAlertSnapshotStore.java`
- `IncidentStore.java`
- `PostgresIncidentStore.java`
- `InMemoryIncidentStore.java`
- `AlertPriorityQueue.java`

### Service Layer (2 files)
- `AlertQueryService.java`
- `AlertQueryController.java`

### Background Tasks (1 file)
- `CorrelationPostProcessor.java`

### Tests (4 files)
- `AlertQueryControllerTest.java`
- `AlertStoreSeamTest.java`
- `AlertEngineApplicationIT.java`
- `PostgresAlertStoreIT.java`

### Documentation (1 file)
- `.postman.json` (created)

---

## Deployment Notes

1. **No database migrations required** - schema already has tenant_id columns
2. **API clients must update** - all query endpoints now require `X-Tenant-Id` header
3. **Kong gateway compatibility** - `/api/v1/` prefix now supported
4. **Backward compatibility** - `/v1/` paths still work
5. **Internal operations safe** - correlation engine has separate non-exposed methods

---

## Security Impact

**Before:** 
- 🚨 Any tenant could access ALL incidents and alerts across the platform
- 🚨 Multi-tenant data leak vulnerability
- 🚨 Compliance violation (data isolation requirement)

**After:**
- ✅ Complete tenant isolation enforced at all layers
- ✅ Mandatory tenant header on all query endpoints
- ✅ Fail-safe design (empty results for invalid tenant IDs)
- ✅ Internal system operations properly separated
- ✅ Full test coverage for tenant isolation

**Risk Reduction:** Critical vulnerability eliminated
