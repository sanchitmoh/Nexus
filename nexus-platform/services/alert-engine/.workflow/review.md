# Alert Engine Security Review

## Review Summary

**Verdict:** ✅ APPROVED

All critical security vulnerabilities and routing issues have been successfully fixed. The implementation properly enforces tenant isolation at all layers and includes comprehensive test coverage.

---

## Task Requirements Verification

### ✅ 1. Multi-Tenant Data Leak in `findAll()` - FIXED

**Issue:** The `findAll()` method returned incidents across all tenants without tenant scoping.

**Fix Verification:**
- **IncidentStore.java (line 10-14):** Interface now only exposes `findByTenant(String tenantId)` method. The vulnerable `findAll()` method has been completely removed.
- **PostgresIncidentStore.java (line 60-70):** Implements tenant filtering with SQL `WHERE tenant_id = ?` clause and additional JSONB filtering for safety.
- **InMemoryIncidentStore.java (line 20-27):** Filters by `tenantId.equals(i.tenantId())` with null/blank validation.

**Evidence:** Both implementations return empty list for null/blank tenant IDs and filter correctly by tenant.

### ✅ 2. URL Path Mismatch - FIXED

**Issue:** Service used `/v1/` path prefix but Kong gateway expects `/api/v1/`.

**Fix Verification:**
- **AlertQueryController.java (line 23):** `@GetMapping({"/v1/alerts/open", "/api/v1/alerts/open"})`
- **AlertQueryController.java (line 28):** `@GetMapping({"/v1/alerts/priority", "/api/v1/alerts/priority"})`
- **AlertQueryController.java (line 35):** `@GetMapping({"/v1/incidents", "/api/v1/incidents"})`

**Evidence:** All three query endpoints now support both paths, ensuring backward compatibility and Kong routing.

### ✅ 3. Tenant Isolation Audit - COMPLETE

**All REST Endpoints with Mandatory Tenant Headers:**

1. **`GET /api/v1/alerts/open`** (line 24)
   - `@RequestHeader("X-Tenant-Id") String tenantId`
   - Calls `alertQueryService.openAlerts(tenantId)`

2. **`GET /api/v1/alerts/priority`** (line 29-31)
   - `@RequestHeader("X-Tenant-Id") String tenantId`
   - Calls `alertQueryService.priorityQueue(tenantId, limit)`

3. **`GET /api/v1/incidents`** (line 36)
   - `@RequestHeader("X-Tenant-Id") String tenantId`
   - Calls `incidentStore.findByTenant(tenantId)`

**Service Layer Tenant Scoping:**

4. **AlertQueryService.openAlerts()** (line 29)
   - Calls `snapshotStore.loadOpen(tenantId)` with mandatory tenant parameter

5. **AlertQueryService.priorityQueue()** (line 33)
   - Calls `priorityQueue.top(tenantId, limit)` with tenant filtering

6. **AlertPriorityQueue.top()** (line 24-32)
   - Returns empty list for null/blank tenantId
   - Filters: `alert -> tenantId.equals(alert.tenantId())`

**Store Layer Tenant Filtering:**

7. **AlertSnapshotStore.loadOpen()** 
   - PostgresAlertSnapshotStore (line 34-41): SQL `WHERE tenant_id = ?`
   - InMemoryAlertSnapshotStore (line 22-29): Stream filter by tenantId

8. **IncidentStore.findByTenant()**
   - PostgresIncidentStore (line 60-70): SQL `WHERE tenant_id = ?` + JSONB validation
   - InMemoryIncidentStore (line 20-27): Stream filter by tenantId

**Internal System Operations (NOT exposed via REST):**

9. **AlertQueryService.allOpenAlertsForCorrelation()** (line 42-44)
   - Documented as internal method for correlation engine
   - Calls `snapshotStore.loadAllOpenForSystemUse()`
   - Used by CorrelationPostProcessor scheduled background job
   - CorrelationEngine.correlate() groups alerts by tenant internally (CorrelationEngine.java line 20-23)

10. **AlertSnapshotStore.loadAllOpenForSystemUse()**
    - PostgresAlertSnapshotStore (line 43-47): No tenant filter (intentional for system use)
    - InMemoryAlertSnapshotStore (line 31-35): No tenant filter (intentional for system use)
    - Both clearly documented as internal system operation

**Message Consumer Tenant Propagation:**

11. **AnomalyScoredConsumer.consume()** (line 23-27)
    - Receives AnomalyScoredEvent which contains `tenantId` field
    - Passes event to AlertEvaluationService.evaluate()
    - AlertEvaluationService extracts `anomaly.tenantId()` and creates OpenAlert command (AlertEvaluationService.java line 20)
    - Tenant ID propagates through entire alert lifecycle

---

## Security Analysis

### No Tenant Leaks Found

**Entry Points Analyzed:**
- ✅ REST endpoints: All 3 require `X-Tenant-Id` header
- ✅ Kafka consumers: Tenant ID from event message
- ✅ Query services: All public methods accept tenantId parameter
- ✅ Store implementations: All filter by tenant or return empty for null/blank
- ✅ Priority queue: Filters by tenant before returning results

**Internal System Operations:**
- Background correlation engine loads all tenants but processes each tenant's alerts separately
- Not exposed via REST API
- Properly documented as system-internal operation

### CQRS and Event Sourcing Patterns

**Verification:**
- ✅ Command/Query separation maintained (AlertCommandService vs AlertQueryService)
- ✅ Event store append-only (AlertEventStore.append())
- ✅ Snapshots derived from events (AlertSnapshotStore.upsert() called after event fold)
- ✅ Tenant ID immutably stored in AlertState and IncidentEvent records

---

## Test Coverage Verification

### Unit Tests Passing: 16/16

**Tenant Isolation Tests:**

1. **AlertStoreSeamTest.inMemoryIncidentStoreEnforcesTenantIsolation()** (line 36-47)
   - Creates incidents for tenant-a and tenant-b
   - Asserts tenant-a only sees their incident
   - Asserts tenant-b only sees their incident
   - Asserts tenant-c gets empty results

2. **AlertQueryControllerTest.incidentsReturnsOnlyRequestingTenantData()** (line 25-45)
   - Saves incidents for tenant-a and tenant-b
   - Verifies controller returns only matching tenant data
   - Verifies unknown tenant gets empty results

3. **AlertQueryControllerTest.incidentsWithNullOrBlankTenantReturnsEmpty()** (line 73-82)
   - Verifies null tenant returns empty
   - Verifies blank tenant returns empty

**Mandatory Header Tests:**

4. **AlertQueryControllerTest.incidentsEndpointEnforcesMandatoryTenantHeaderAnnotation()** (line 47-61)
   - Verifies `@RequestHeader("X-Tenant-Id")` annotation present
   - Verifies `required=true`
   - Verifies dual path support: `/v1/incidents` and `/api/v1/incidents`

5. **AlertQueryControllerTest.openAlertsEndpointEnforcesMandatoryTenantHeader()** (line 84-98)
   - Verifies `@RequestHeader("X-Tenant-Id")` annotation present
   - Verifies dual path support

6. **AlertQueryControllerTest.priorityAlertsEndpointEnforcesMandatoryTenantHeader()** (line 100-114)
   - Verifies `@RequestHeader("X-Tenant-Id")` annotation present
   - Verifies dual path support

**Build Verification:**
- Maven test suite: BUILD SUCCESS
- All 16 tests passing
- No test failures or compilation errors

---

## Findings

**No blockers identified.**

All critical security vulnerabilities have been properly fixed:
- Multi-tenant data leak eliminated through consistent tenant filtering
- URL routing mismatch resolved with dual path support
- All REST endpoints require tenant headers
- Comprehensive test coverage confirms tenant isolation
- No reachable code paths that bypass tenant scoping

---

## Conclusion

The Alert Engine service now properly enforces tenant isolation at all layers (REST, service, and store). The implementation follows existing CQRS and event sourcing patterns, maintains backward compatibility through dual path support, and includes robust test coverage to prevent regression.

**Recommendation:** APPROVED for deployment.
