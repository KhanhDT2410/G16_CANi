import React from 'react';
import { ArrowRight, Clock, Pencil, QrCode, Shirt, Sparkles, Trash2, UserPlus } from 'lucide-react';
import EmergencyTriggerButton from '../EmergencyTriggerButton';
import WageReviewBadge from '../../../../components/common/WageReviewBadge';
import {
  canEoCancelShift,
  getDynamicEventStatus,
  getDynamicShiftStatus,
  getShiftStaffingSummary,
} from '../../utils/eventHelpers';

/**
 * EventDetailShiftCard - Thẻ hiển thị 1 ca làm việc với phân cấp hành động rõ ràng:
 * - Nhóm nguy hiểm/khẩn cấp (trái): Điều phối khẩn cấp, Hủy ca
 * - Nhóm thứ cấp (giữa/phải): Sửa ca, Mã mời, Điểm danh & Mã QR
 * - Hành động chính (phải cùng): Quản Lý Ca & Nhân Sự
 */
export default function EventDetailShiftCard({
  shift,
  event,
  inChromeTab = false,
  asPage = false,
  skillSummaryText = '',
  dispatchResult = null,
  formatTime,
  onCloseModal,
  onOpenInvite,
  onEditShift,
  onCancelShift,
  onOpenShiftQr,
  onOpenShiftWorkspace,
}) {
  const shiftConfirmed = shift.confirmedWorkers || 0;
  const shiftRequired = shift.requiredWorkers || 1;
  const shiftRate = Math.round((shiftConfirmed / shiftRequired) * 100);
  const shDynStatus = getDynamicShiftStatus(shift, event?.status);
  const evtDynStatus = getDynamicEventStatus(event);
  const isDraft = event?.status === 'DRAFT' || shift?.status === 'DRAFT';
  const isShiftEndedOrCancelled =
    shDynStatus.code === 'COMPLETED' ||
    shDynStatus.code === 'CANCELLED' ||
    evtDynStatus.code === 'COMPLETED' ||
    evtDynStatus.code === 'CANCELLED' ||
    event?.status === 'COMPLETED' ||
    event?.status === 'CANCELLED' ||
    shift?.status === 'COMPLETED' ||
    shift?.status === 'CANCELLED';

  const hasCustomArrival =
    shift.arrivalTime &&
    shift.startTime &&
    new Date(shift.arrivalTime).getTime() !== new Date(shift.startTime).getTime();

  const hasRequiredSkills =
    (Array.isArray(shift.skillRequirements) &&
      shift.skillRequirements.some((r) => r.requirementType !== 'PREFERRED')) ||
    (Array.isArray(shift.requiredSkills) && shift.requiredSkills.length > 0);

  const isEmergencyActive = Boolean(shift.emergency && shiftRequired > shiftConfirmed);
  const summary = isEmergencyActive ? getShiftStaffingSummary(shift, event) : null;
  const hasCandidates =
    dispatchResult && typeof dispatchResult.hasCandidates === 'boolean'
      ? dispatchResult.hasCandidates
      : summary?.hasCandidates;

  const progressToneClass =
    shiftRate >= 100 ? 'is-full' : shiftRate === 0 && !isDraft ? 'is-empty' : 'is-recruiting';

  return (
    <div className={`detail-shift-card ${inChromeTab ? 'is-chrome-connected' : ''}`}>
      <div className="shift-card-header">
        <div className="shift-card-title-group">
          <span className="shift-job-badge">{shift.jobType}</span>
          <WageReviewBadge wageReview={shift.wageReview} compact />
          <span className="shift-time-badge">
            <Clock size={12} aria-hidden="true" />
            <span>
              {formatTime(shift.startTime, '08:00')} – {formatTime(shift.endTime, '12:00')}
            </span>
            {hasCustomArrival && (
              <span className="ed-shift-arrival">
                (Có mặt {formatTime(shift.arrivalTime, '')})
              </span>
            )}
          </span>
          <span
            className="ed-shift-status-pill"
            style={{
              backgroundColor: shDynStatus.bg,
              color: shDynStatus.color,
              borderColor: shDynStatus.border,
            }}
          >
            ● {shDynStatus.label}
          </span>
        </div>

        <div className="shift-wage-tag">
          {new Intl.NumberFormat('vi-VN').format(shift.hourlyWage || 50000)} đ/h
          {shift.wageReview?.pendingHourlyWage != null && shift.wageReview?.status !== 'APPROVED' && (
            <span style={{ display: 'block', fontSize: '0.75rem', color: '#b45309', fontWeight: 600 }}>
              Đề xuất mới: {new Intl.NumberFormat('vi-VN').format(shift.wageReview.pendingHourlyWage)} đ/h ({shift.wageReview.status === 'PENDING' ? 'Chờ duyệt' : 'Từ chối'})
            </span>
          )}
          {shift.allowance > 0 && (
            <span className="ed-shift-allowance">
              +{new Intl.NumberFormat('vi-VN').format(shift.allowance)}đ phụ cấp
            </span>
          )}
        </div>
      </div>

      {shift.wageReview?.status === 'REJECTED' && shift.wageReview?.reviewNote && (
        <div
          style={{
            marginTop: '8px',
            marginBottom: '6px',
            padding: '8px 12px',
            borderRadius: '8px',
            background: '#fef2f2',
            border: '1px solid #fecaca',
            color: '#991b1b',
            fontSize: '0.82rem',
          }}
        >
          <strong>Lý do từ chối kiểm duyệt lương:</strong> {shift.wageReview.reviewNote}
        </div>
      )}

      {/* Nhãn kỹ năng, đồng phục & ảnh minh họa gọn */}
      <div className="ed-shift-tags-row">
        {skillSummaryText ? (
          <span
            className={`ed-skill-pill ${hasRequiredSkills ? 'is-required' : 'is-preferred'}`}
            title={
              hasRequiredSkills
                ? 'Yêu cầu kỹ năng bắt buộc'
                : 'Kỹ năng ưu tiên'
            }
          >
            <Sparkles size={12} aria-hidden="true" />
            <span>{skillSummaryText}</span>
          </span>
        ) : (
          <span className="ed-skill-pill is-general">
            Ca phổ thông
          </span>
        )}

        {shift.dressCode && (
          <span className="ed-dresscode-pill">
            <Shirt size={12} aria-hidden="true" />
            <span>{shift.dressCode}</span>
          </span>
        )}
      </div>

      {shift.imageUrl && (
        <div className="ed-shift-thumb-row">
          <img
            src={shift.imageUrl}
            alt={shift.jobType}
            className="ed-shift-thumb-img"
            onError={(e) => {
              e.target.style.display = 'none';
            }}
          />
        </div>
      )}

      {/* Tiến độ tuyển dụng */}
      <div className="shift-card-body">
        <div className="shift-worker-progress">
          <div className="progress-labels">
            <span className="progress-title">
              Đã chốt: <strong>{shiftConfirmed} / {shiftRequired}</strong>
            </span>
            <span className={`progress-percent ${progressToneClass}`}>{shiftRate}%</span>
          </div>
          <div className="progress-track">
            <div
              className={`progress-fill ${progressToneClass}`}
              style={{ width: `${Math.min(100, shiftRate)}%` }}
            />
          </div>
        </div>

        {/* Phân cấp nút thao tác rõ ràng */}
        <div className="ed-shift-actions-bar">
          <div className="ed-shift-actions-left">
            {!isShiftEndedOrCancelled && (
              isEmergencyActive ? (
                <span className="ed-emergency-active-pill">
                  {hasCandidates ? 'Đang điều phối khẩn cấp' : 'Đã bật điều phối · Chưa tìm được ứng viên'}
                </span>
              ) : (
                <EmergencyTriggerButton shift={shift} event={event} compact />
              )
            )}

            {!isShiftEndedOrCancelled && onCancelShift && canEoCancelShift(shift, event) && (
              <button
                type="button"
                className="btn-shift-action is-danger-ghost"
                onClick={() => onCancelShift(shift)}
              >
                <Trash2 size={13} aria-hidden="true" />
                <span>Hủy ca</span>
              </button>
            )}
          </div>

          <div className="ed-shift-actions-right">
            {!isShiftEndedOrCancelled && onEditShift && (
              <button
                type="button"
                className="btn-shift-action is-secondary"
                onClick={() => onEditShift(shift)}
              >
                <Pencil size={13} aria-hidden="true" />
                <span>Sửa ca</span>
              </button>
            )}

            {!isDraft && !isShiftEndedOrCancelled && onOpenInvite && (
              <button
                type="button"
                className="btn-shift-action is-secondary"
                onClick={() => {
                  if (!asPage) onCloseModal?.();
                  onOpenInvite(shift, event);
                }}
              >
                <UserPlus size={13} aria-hidden="true" />
                <span>Mã mời</span>
              </button>
            )}

            {!isDraft && !isShiftEndedOrCancelled && (onOpenShiftQr || onOpenShiftWorkspace) && (
              <button
                type="button"
                className="btn-shift-action is-qr"
                onClick={() =>
                  onOpenShiftQr ? onOpenShiftQr(shift, event) : onOpenShiftWorkspace?.(shift)
                }
              >
                <QrCode size={13} aria-hidden="true" />
                <span>Điểm danh &amp; QR</span>
              </button>
            )}

            {!isDraft && (
              <button
                type="button"
                className="btn-shift-action is-primary"
                onClick={() => onOpenShiftWorkspace?.(shift)}
              >
                <span>Chi tiết ca</span>
                <ArrowRight size={13} aria-hidden="true" />
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
