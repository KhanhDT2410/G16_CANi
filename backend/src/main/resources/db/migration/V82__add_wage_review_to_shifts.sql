-- V82: Add single JSONB column wage_review to shifts for Abnormal Wage Validation & Admin Approval
ALTER TABLE shifts
    ADD COLUMN IF NOT EXISTS wage_review JSONB;
