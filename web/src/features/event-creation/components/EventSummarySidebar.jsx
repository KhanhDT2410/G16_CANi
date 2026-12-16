import React from 'react';
import { formatDateTimeDisplay } from '../utils/shiftFormHelpers';

/**
 * EventSummarySidebar - Khối tóm tắt sticky bên phải trong Bước 2 & Bước 3.
 */
export default function EventSummarySidebar({
  currentStep,
  posterUrl,
  eventName,
  eventMode = 'INVITE',
  startTime,
  endTime,
  activeAddress,
  regionInfo,
  shiftsList,
  totalWorkers,
  totalEstimatedCost,
}) {
  const isInviteMode = String(eventMode || 'INVITE').toUpperCase() === 'INVITE';
  return (
    <aside className="ecw-summary-card" aria-label="Tóm tắt sự kiện">
      <h2 className="ecw-summary-title">
        <span>Tóm tắt sự kiện</span>
        <span className="ecw-summary-step-pill">Bước {currentStep}/3</span>
      </h2>

      {posterUrl && (
        <div className="ecw-summary-poster">
          <img src={posterUrl} alt="Poster sự kiện" onError={(e) => (e.target.style.display = 'none')} />
        </div>
      )}

      <div className="ecw-summary-rows">
        <div className="ecw-summary-row">
          <span className="ecw-summary-label">Tên sự kiện</span>
          <span className="ecw-summary-val">{eventName || 'Chưa đặt tên'}</span>
        </div>
        <div className="ecw-summary-row">
          <span className="ecw-summary-label">Hình thức tuyển dụng</span>
          <span className="ecw-summary-val">
            {isInviteMode ? 'Mời trực tiếp (Miễn phí)' : 'Tìm nhân sự tự động (Matching)'}
          </span>
        </div>
        <div className="ecw-summary-row">
          <span className="ecw-summary-label">Thời gian</span>
          <span className="ecw-summary-val">
            {formatDateTimeDisplay(startTime)} → {formatDateTimeDisplay(endTime)}
          </span>
        </div>
        <div className="ecw-summary-row">
          <span className="ecw-summary-label">Địa điểm &amp; Vùng lương</span>
          <span className="ecw-summary-val">
            {activeAddress ||
              (regionInfo.isResolved ? 'Đã ghim vị trí trên bản đồ (chưa nhập tên đường)' : 'Chưa chọn địa chỉ')}
          </span>
          <span className={`ecw-summary-region ${regionInfo.isResolved ? 'is-resolved' : ''}`}>
            {regionInfo.isResolved
              ? `${regionInfo.regionLabel} • Tối thiểu ${regionInfo.wage.toLocaleString('vi-VN')}đ/h`
              : 'Chưa xác định khu vực (chọn điểm trên bản đồ)'}
          </span>
        </div>
      </div>

      <div className="ecw-summary-kpis">
        <div className="ecw-summary-kpi">
          <span>Số ca đã tạo</span>
          <strong>{shiftsList.length} ca</strong>
        </div>
        <div className="ecw-summary-kpi">
          <span>Tổng nhân sự</span>
          <strong>{totalWorkers} người</strong>
        </div>
        <div className="ecw-summary-kpi is-full">
          <span>Chi phí nhân sự dự kiến</span>
          <strong className="is-money">{totalEstimatedCost.toLocaleString('vi-VN')} đ</strong>
        </div>
      </div>

      {shiftsList.length > 0 && (
        <div className="ecw-summary-shifts-mini">
          <span className="ecw-summary-label">Các ca đã thêm</span>
          {shiftsList.map((s, i) => (
            <div key={s.shiftId || i} className="ecw-summary-shift-item">
              <span className="ecw-summary-shift-name">
                #{i + 1} {s.jobType}
              </span>
              <span className="ecw-summary-shift-workers">{s.requiredWorkers} người</span>
            </div>
          ))}
        </div>
      )}
    </aside>
  );
}
