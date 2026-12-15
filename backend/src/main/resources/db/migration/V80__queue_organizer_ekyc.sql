ALTER TABLE eo_ekyc_verifications ADD COLUMN background_queued_at TIMESTAMPTZ;

CREATE INDEX idx_eo_ekyc_background_queue
    ON eo_ekyc_verifications (background_queued_at)
    WHERE background_queued_at IS NOT NULL AND status = 'PROCESSING' AND legal_hold = FALSE;
