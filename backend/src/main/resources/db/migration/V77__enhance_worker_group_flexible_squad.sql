-- =============================================================================
-- Migration V77: Nâng cấp Worker Group sang mô hình Flexible Roster Squad
-- - Hạ ngưỡng min_size mặc định từ 5 xuống 2 để hỗ trợ đội linh hoạt (2..20 người).
-- - Thêm unique index chống trùng tên nhóm đang hoạt động (case-insensitive).
-- - Thêm index tối ưu pre-filter Group Dispatch và Slot Decay Auto-Expiry.
-- =============================================================================

ALTER TABLE worker_groups
    ALTER COLUMN min_size SET DEFAULT 2;

CREATE UNIQUE INDEX IF NOT EXISTS idx_worker_groups_name_lower_unique
    ON worker_groups (LOWER(TRIM(name)))
    WHERE is_active = true;

CREATE INDEX IF NOT EXISTS idx_worker_groups_active_size
    ON worker_groups (is_active, min_size, member_count)
    WHERE is_active = true;

CREATE INDEX IF NOT EXISTS idx_dispatch_proposals_shift_source_status
    ON dispatch_proposals (shift_id, source, status);
