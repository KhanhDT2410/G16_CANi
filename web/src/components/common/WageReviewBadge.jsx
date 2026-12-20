import React from 'react';
import { AlertCircle, CheckCircle2, Clock } from 'lucide-react';

const STATUS_CONFIG = {
  PENDING: {
    label: 'Chờ kiểm duyệt',
    bg: '#fef3c7',
    color: '#b45309',
    border: '#fde68a',
    Icon: Clock,
  },
  APPROVED: {
    label: 'Đã phê duyệt',
    bg: '#d1fae5',
    color: '#047857',
    border: '#a7f3d0',
    Icon: CheckCircle2,
  },
  REJECTED: {
    label: 'Bị từ chối',
    bg: '#fee2e2',
    color: '#b91c1c',
    border: '#fecaca',
    Icon: AlertCircle,
  },
};

/**
 * WageReviewBadge - Hiển thị trạng thái kiểm duyệt mức lương của Shift cho EO.
 * Không render nếu shift không có wageReview.
 */
export default function WageReviewBadge({ wageReview, compact = false }) {
  if (!wageReview || !wageReview.status) return null;
  const cfg = STATUS_CONFIG[wageReview.status];
  if (!cfg) return null;
  const { Icon } = cfg;

  return (
    <span
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: '4px',
        padding: compact ? '2px 8px' : '3px 10px',
        borderRadius: '999px',
        fontSize: compact ? '0.72rem' : '0.76rem',
        fontWeight: 600,
        backgroundColor: cfg.bg,
        color: cfg.color,
        border: `1px solid ${cfg.border}`,
        whiteSpace: 'nowrap',
      }}
      title={
        wageReview.status === 'REJECTED' && wageReview.reviewNote
          ? `Lý do từ chối: ${wageReview.reviewNote}`
          : undefined
      }
    >
      <Icon size={12} aria-hidden="true" />
      <span>{cfg.label}</span>
    </span>
  );
}
