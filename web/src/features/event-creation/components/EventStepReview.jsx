import React from 'react';
import { ArrowLeft, Bookmark, Pencil, Rocket, ShieldCheck } from 'lucide-react';
import { computeShiftCost, formatDateTimeDisplay } from '../utils/shiftFormHelpers';

/**
 * EventStepReview - Bước 3: Kiểm tra tổng quan, sửa nhanh từng phần và chọn Lưu Nháp hoặc Đăng Tuyển.
 */
export default function EventStepReview({
  eventName,
  posterUrl,
  startTime,
  endTime,
  activeAddress,
  regionInfo,
  shiftsList,
  totalWorkers,
  totalEstimatedCost,
  submitting,
  onJumpToStep1,
  onEditShiftAtStep2,
  onBackToStep2,
  onSaveAsDraft,
  onActivateMatching,
}) {
  return (
    <div className="animate-fade-in-up">
      <div className="ecw-step-intro">
        <div>
          <h3>Bước 3: Xác Nhận Thông Tin &amp; Kích Hoạt Tìm Kiếm Nhân Sự</h3>
          <p>
            Kiểm tra lại toàn bộ thông tin sự kiện, địa chỉ và từng ca làm việc trước khi lưu bản nháp hoặc đăng tuyển ngay.
          </p>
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
                {regionInfo.regionLabel} • Sàn {regionInfo.wage.toLocaleString('vi-VN')} đ/giờ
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
          <span className="ecw-review-total-label">Tổng dự toán thù lao ca:</span>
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

      <div className="ecw-policy-banner">
        <div className="ecw-policy-title">
          <ShieldCheck size={16} aria-hidden="true" />
          <span>Chính Sách Gói Dịch Vụ &amp; Hạn Mức Sự Kiện</span>
        </div>
        <p className="ecw-policy-desc">
          Khi bấm <strong>Đăng Tuyển &amp; Tìm Người Ngay</strong>, hệ thống sẽ trừ <strong>1 sự kiện</strong> trong gói dịch vụ của bạn. Nếu bấm <strong>Lưu Bản Nháp</strong>, sự kiện sẽ được lưu lại mà chưa trừ lượt gói cước.
        </p>
      </div>

      <div className="ecw-footer-bar ecw-sticky-footer">
        <button type="button" className="ecw-btn-secondary" onClick={onBackToStep2} disabled={submitting}>
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay Lại Sửa Ca</span>
        </button>

        <div className="ecw-footer-actions">
          <button type="button" onClick={onSaveAsDraft} disabled={submitting} className="ecw-btn-draft">
            <Bookmark size={15} aria-hidden="true" />
            <span>Lưu Bản Nháp</span>
          </button>

          <button type="button" className="ecw-btn-primary" disabled={submitting} onClick={onActivateMatching}>
            <Rocket size={15} aria-hidden="true" />
            <span>{submitting ? 'Đang đăng tuyển...' : 'Đăng Tuyển & Tìm Người Ngay'}</span>
          </button>
        </div>
      </div>
    </div>
  );
}
