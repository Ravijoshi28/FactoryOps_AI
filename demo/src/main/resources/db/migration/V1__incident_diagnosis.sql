-- Additive migration for the Phase 4 diagnosis workflow.
ALTER TABLE incidents
    ADD COLUMN IF NOT EXISTS diagnosis_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS diagnosis_updated_at TIMESTAMPTZ;
UPDATE incidents SET diagnosis_updated_at = created_at AT TIME ZONE 'UTC'
    WHERE diagnosis_updated_at IS NULL;

CREATE TABLE IF NOT EXISTS incident_diagnoses (
    id BIGSERIAL PRIMARY KEY,
    incident_id BIGINT NOT NULL REFERENCES incidents(id),
    version INTEGER NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    status VARCHAR(30) NOT NULL,
    diagnosis_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_diagnosis_incident_version UNIQUE (incident_id, version),
    CONSTRAINT uk_diagnosis_idempotency_key UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_diagnoses_incident_created
    ON incident_diagnoses (incident_id, created_at DESC);
