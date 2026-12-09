import React from 'react';
import { Clock, Wallet } from 'lucide-react';
import StatusBadge from '../../../components/common/StatusBadge';
import './EmergencyDispatch.css';

/**
 * EmergencyShiftInfoCard - Khối tóm tắt ca làm việc và số lượng nhân sự đang thiếu.
 */
export default function EmergencyShiftInfoCard({ shift, event, summary, wageFormatted }) {
  return (
    <div className="emg-shift-card">
      <div className="emg-shift-card-top">
        <span className="emg-shift-card-title">
          {shift?.jobType} {event?.name ? `— ${event.name}` : ''}
        </span>
        <StatusBadge tone="danger" size="sm" dot>
          Thiếu {summary?.missing} người
        </StatusBadge>
      </div>
      <div className="emg-shift-card-meta">
        <span className="emg-meta-item">
          <Clock size={14} aria-hidden="true" />
          <span>
            <strong>Bắt đầu:</strong> {summary?.startTimeText}
          </span>
        </span>
        <span className="emg-meta-item">
          <Wallet size={14} aria-hidden="true" />
          <span>
            <strong>Thù lao:</strong> {wageFormatted}
          </span>
        </span>
      </div>
    </div>
  );
}
