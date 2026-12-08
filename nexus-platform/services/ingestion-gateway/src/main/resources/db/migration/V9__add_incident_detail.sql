-- Full correlated IncidentEvent payload, so the alert-engine aggregate reconstructs
-- losslessly while the normalised columns (severity/state/service_id) serve cross-service
-- SQL (query-api). Nullable + additive: safe for existing rows and other readers.
ALTER TABLE incidents ADD COLUMN IF NOT EXISTS detail JSONB;
