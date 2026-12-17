import React from 'react';
import { Zap } from 'lucide-react';
import { getShiftStaffingSummary } from '../utils/eventHelpers';
import { openEmergencyPromptForShift } from '../utils/emergencyPrompt';
import './EmergencyDispatch.css';

/**
 * Nút "Kích hoạt khẩn cấp" cho ca làm việc.
 */
export default function EmergencyTriggerButton({ shift, event, compact = false }) {
  const summary = getShiftStaffingSummary(shift, event);

  if (
    !shift?.shiftId ||
    summary.isInviteMode ||
    summary.isDraft ||
    summary.isCancelled ||
    summary.isCompleted ||
    summary.isSuspended ||
    summary.missing <= 0 ||
    summary.isEmergency
  ) {
    return null;
  }

  const canActivateNow = Boolean(
    summary.canTriggerEmergency && (summary.withinManualWindow || summary.isInProgress)
  );
  if (summary.isInProgress && !canActivateNow) {
    return null;
  }

  const disabledReason =
    summary.emergencyBlockReason || 'Chỉ kích hoạt được trong vòng 24 giờ trước giờ bắt đầu ca.';

  return (
    <button
      type="button"
      disabled={!canActivateNow}
      title={
        canActivateNow
          ? 'Mở xác nhận kích hoạt điều phối khẩn cấp tìm nhân sự thay thế'
          : disabledReason
      }
      onClick={(e) => {
        e.stopPropagation();
        if (!canActivateNow) return;
        openEmergencyPromptForShift(shift.shiftId, event?.eventId || shift.eventId);
      }}
      className={`emg-trigger-btn ${compact ? 'is-compact' : ''}`}
    >
      <Zap size={14} aria-hidden="true" />
      <span>{canActivateNow ? 'Kích hoạt khẩn cấp' : 'Kích hoạt khẩn cấp (Mở trước 24h)'}</span>
    </button>
  );
}
