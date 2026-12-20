import React from 'react';
import { AlertTriangle, ArrowLeft, Bookmark, CreditCard, Pencil, Rocket, ShieldCheck, UserPlus } from 'lucide-react';
import WageReviewBadge from '../../../components/common/WageReviewBadge';
import { computeShiftCost } from '../../../pages/eo/utils/wageCalculationHelpers';
import { formatDateTimeDisplay } from '../utils/shiftFormHelpers';

/**
 * EventStepReview - Bước 3: Kiểm tra tổng quan, sửa nhanh từng phần và chọn Lưu Nháp hoặc Đăng Tuyển.
 */
export default function EventStepReview({
  eventName,
  eventMode = 'INVITE',
  posterUrl,
  startTime,
  endTime,
  activeAddress,
  regionInfo,
  shiftsList,
  totalWorkers,
  totalEstimatedCost,
  submitting,
  hasMatchingQuota = false,
  loadingSubscription = false,
  subscriptionInfo = null,
  onJumpToStep1,
  onEditShiftAtStep2,
  onBackToStep2,
  onSaveAsDraft,
  onActivateMatching,
  onSwitchToInviteAndPublish,
  onGoToSubscription,
}) {
  const isInviteMode = String(eventMode || 'INVITE').toUpperCase() === 'INVITE';
  const isMatchingBlocked = !isInviteMode && !loadingSubscription && !hasMatchingQuota;
  const remainingEvents = Number(subscriptionInfo?.remainingEvents ?? 0);
  const wageReviewBlockedShifts = (shiftsList || []).filter(
    (s) => s?.wageReview && s.wageReview.status !== 'APPROVED'
  );
  const isWageReviewBlocked = wageReviewBlockedShifts.length > 0;

  return (
    <div className="animate-fade-in-up">
      <div className="ecw-step-intro">
        <div>
          <h3>Xác nhận &amp; đăng tuyển</h3>
        </div>
      </div>

      {posterUrl && (
        <div className="ecw-poster-preview ecw-review-poster">
          <img src={posterUrl} alt={eventName} onError={(e) => (e.target.style.display = 'none')} />
        </div>
      )}

      <div className="ecw-review-summary-card">
        <div className="ecw-review-card-head">
          <h4 className="ecw-review-card-title">Thông tin sự kiện &amp; Địa điểm</h4>
          <button type="button" className="ecw-quick-edit-btn" onClick={onJumpToStep1}>
            <Pencil size={13} aria-hidden="true" />
            <span>Sửa thông tin</span>
          </button>
        </div>

        <div className="ecw-review-grid">
          <div className="ecw-review-item is-full">
            <span className="ecw-review-label">Tên sự kiện</span>
            <span className="ecw-review-value ecw-review-event-name">{eventName}</span>
          </div>

          <div className="ecw-review-item is-full">
            <span className="ecw-review-label">Hình thức tuyển dụng</span>
            <span className="ecw-review-value">
              {isInviteMode
                ? 'Mời trực tiếp · Miễn phí · Không trừ lượt gói'
                : `Tìm nhân sự tự động · ${hasMatchingQuota ? `Còn ${remainingEvents} lượt gói` : 'Cần mua gói còn lượt'}`}
            </span>
          </div>

          <div className="ecw-review-item">
            <span className="ecw-review-label">Thời gian tổ chức</span>
            <span className="ecw-review-value">
              {formatDateTimeDisplay(startTime)} → {formatDateTimeDisplay(endTime)}
            </span>
          </div>

          <div className="ecw-review-item">
            <span className="ecw-review-label">Địa điểm &amp; Vùng lương</span>
            <span className="ecw-review-value">{activeAddress || 'Chưa cập nhật địa chỉ cụ thể'}</span>
            {regionInfo?.isResolved && (
              <span className="ecw-review-region-sub">
                {regionInfo.regionLabel} • Tối thiểu {regionInfo.wage.toLocaleString('vi-VN')} đ/giờ
              </span>
            )}
          </div>

          <div className="ecw-review-item">
            <span className="ecw-review-label">Tổng số ca làm việc</span>
            <span className="ecw-review-value">{shiftsList.length} ca</span>
          </div>

          <div className="ecw-review-item">
            <span className="ecw-review-label">Tổng nhân sự cần tuyển</span>
            <span className="ecw-review-value ecw-review-highlight">{totalWorkers} nhân sự</span>
          </div>
        </div>

        <div className="ecw-review-total-bar">
          <span className="ecw-review-total-label">Tổng chi phí nhân sự dự kiến:</span>
          <strong className="ecw-review-total-amount">{totalEstimatedCost.toLocaleString('vi-VN')} đ</strong>
        </div>
      </div>

      {shiftsList.length > 0 && (
        <div className="ecw-review-shifts-list" aria-label="Danh sách các ca đã thiết lập">
          {shiftsList.map((shift, idx) => (
            <div key={shift.shiftId || idx} className="ecw-review-shift-row">
              <div className="ecw-review-shift-left">
                <span className="ecw-shift-index-badge">Ca #{idx + 1}</span>
                <strong className="ecw-text-ink">{shift.jobType}</strong>
                <span className="ecw-review-shift-time">
                  {new Date(shift.startTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} –{' '}
                  {new Date(shift.endTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                </span>
              </div>
              <div className="ecw-review-shift-right">
                <WageReviewBadge wageReview={shift.wageReview} compact />
                <span className="ecw-review-highlight">{shift.requiredWorkers} nhân sự</span>
                <strong className="ecw-text-ink">{computeShiftCost(shift).toLocaleString('vi-VN')} đ</strong>
                <button
                  type="button"
                  className="ecw-quick-edit-btn"
                  onClick={() => onEditShiftAtStep2(shift, idx)}
                >
                  <Pencil size={12} aria-hidden="true" />
                  <span>Sửa</span>
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {isWageReviewBlocked && (
        <div className="ecw-policy-banner is-warning" style={{ marginBottom: '12px' }}>
          <div className="ecw-policy-title">
            <AlertTriangle size={15} aria-hidden="true" />
            <span>
              Sự kiện có ca làm việc đang chờ kiểm duyệt mức lương. Vui lòng hoàn tất kiểm duyệt trước khi đăng tuyển:{' '}
              <strong>{wageReviewBlockedShifts.map((s) => s.jobType).join(', ')}</strong>
            </span>
          </div>
        </div>
      )}

      {isMatchingBlocked ? (
        <div className="ecw-policy-banner is-warning">
          <div className="ecw-policy-title">
            <AlertTriangle size={15} aria-hidden="true" />
            <span>
              Chế độ Tìm nhân sự tự động yêu cầu gói dịch vụ còn lượt. Bạn có thể đăng ký gói ngay hoặc chuyển sang Mời trực tiếp (Miễn phí) để mở ca và lấy mã mời.
            </span>
          </div>
        </div>
      ) : (
        <div className="ecw-policy-banner">
          <div className="ecw-policy-title">
            <ShieldCheck size={15} aria-hidden="true" />
            <span>
              {isInviteMode
                ? 'Chế độ Mời trực tiếp hoàn toàn miễn phí — không cần mua gói và không trừ lượt.'
                : 'Đăng tuyển trừ 1 lượt gói dịch vụ (Lưu bản nháp không trừ lượt).'}
            </span>
          </div>
        </div>
      )}

      <div className="ecw-footer-bar ecw-sticky-footer">
        <button type="button" className="ecw-btn-secondary" onClick={onBackToStep2} disabled={submitting}>
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay lại sửa ca</span>
        </button>

        <div className="ecw-footer-actions">
          <button type="button" onClick={onSaveAsDraft} disabled={submitting} className="ecw-btn-draft">
            <Bookmark size={15} aria-hidden="true" />
            <span>Lưu bản nháp</span>
          </button>

          {isMatchingBlocked ? (
            <>
              {onSwitchToInviteAndPublish && (
                <button
                  type="button"
                  className="ecw-btn-secondary"
                  disabled={submitting || isWageReviewBlocked}
                  onClick={onSwitchToInviteAndPublish}
                  title={
                    isWageReviewBlocked
                      ? 'Sự kiện có ca làm việc chưa hoàn tất kiểm duyệt mức lương'
                      : undefined
                  }
                >
                  <UserPlus size={15} aria-hidden="true" />
                  <span>{submitting ? 'Đang chuyển...' : 'Mời trực tiếp (Miễn phí)'}</span>
                </button>
              )}
              {onGoToSubscription && (
                <button
                  type="button"
                  className="ecw-btn-primary"
                  disabled={submitting}
                  onClick={onGoToSubscription}
                >
                  <CreditCard size={15} aria-hidden="true" />
                  <span>Mua gói ngay</span>
                </button>
              )}
            </>
          ) : (
            <button
              type="button"
              className="ecw-btn-primary"
              disabled={submitting || isWageReviewBlocked}
              onClick={onActivateMatching}
              title={
                isWageReviewBlocked
                  ? 'Sự kiện có ca làm việc chưa hoàn tất kiểm duyệt mức lương'
                  : undefined
              }
            >
              <Rocket size={15} aria-hidden="true" />
              <span>
                {submitting
                  ? 'Đang mở đăng tuyển...'
                  : isInviteMode
                    ? 'Đăng tuyển & mở mời (Miễn phí)'
                    : 'Đăng tuyển ngay'}
              </span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
