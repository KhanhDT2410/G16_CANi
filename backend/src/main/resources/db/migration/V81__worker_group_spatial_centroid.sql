-- =============================================================================
-- Migration V81: Tối ưu Group Matching (group-v2.2)
-- - Thêm tọa độ trung tâm (centroid_lat, centroid_lng) trên worker_groups để lọc
--   không gian theo bounding box ngay ở tầng DB (tránh quét nhóm khác thành phố).
-- - Backfill centroid từ trung bình tọa độ các thành viên ACTIVE hiện có.
-- - Thêm index tối ưu truy vấn lịch sử phản hồi đề xuất gần đây của nhóm (Ghost-Group Decay).
-- =============================================================================

ALTER TABLE worker_groups
    ADD COLUMN IF NOT EXISTS centroid_lat DOUBLE PRECISION NULL,
    ADD COLUMN IF NOT EXISTS centroid_lng DOUBLE PRECISION NULL;

UPDATE worker_groups wg
SET centroid_lat = sub.avg_lat,
    centroid_lng = sub.avg_lng
FROM (
    SELECT m.group_id,
           AVG(wp.base_lat) AS avg_lat,
           AVG(wp.base_lng) AS avg_lng
    FROM worker_group_memberships m
    JOIN worker_preferences wp ON wp.worker_id = m.worker_id
    WHERE m.status = 'ACTIVE'
      AND wp.base_lat IS NOT NULL
      AND wp.base_lng IS NOT NULL
      AND (wp.base_lat <> 0 OR wp.base_lng <> 0)
      AND wp.base_lat BETWEEN -90 AND 90
      AND wp.base_lng BETWEEN -180 AND 180
    GROUP BY m.group_id
) sub
WHERE wg.id = sub.group_id
  AND wg.is_active = true;

CREATE INDEX IF NOT EXISTS idx_worker_groups_active_centroid
    ON worker_groups (is_active, centroid_lat, centroid_lng)
    WHERE is_active = true;

CREATE INDEX IF NOT EXISTS idx_dispatch_proposals_group_recent
    ON dispatch_proposals (group_id, created_at DESC)
    WHERE group_id IS NOT NULL;
