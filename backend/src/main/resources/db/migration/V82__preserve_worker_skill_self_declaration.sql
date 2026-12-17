ALTER TABLE worker_skills
    ADD COLUMN self_declared BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE worker_skills
SET self_declared = TRUE
WHERE verification_tier = 'SELF_DECLARED';
