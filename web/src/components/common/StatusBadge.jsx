import React from 'react';
import './StatusBadge.css';

/**
 * StatusBadge - Huy hiệu trạng thái dùng chung theo bảng màu CANi.
 * @param {'neutral'|'primary'|'success'|'warning'|'danger'|'info'} tone
 */
export default function StatusBadge({
  tone = 'neutral',
  size = 'md', // 'sm' | 'md'
  icon = null,
  dot = false,
  className = '',
  children,
}) {
  return (
    <span className={`cani-status-badge is-${tone} size-${size} ${className}`.trim()}>
      {dot && <span className="cani-status-dot" aria-hidden="true" />}
      {icon && <span className="cani-status-icon" aria-hidden="true">{icon}</span>}
      <span>{children}</span>
    </span>
  );
}
