import React from 'react';
import { AlertTriangle, Layers, UserCheck, Users, Wallet } from 'lucide-react';

/**
 * EventDetailKpiGrid - 4 thẻ chỉ số vận hành sự kiện gọn gàng, làm nổi bật cảnh báo thiếu người.
 */
export default function EventDetailKpiGrid({
  totalShifts,
  totalRequired,
  totalConfirmed,
  fillRate,
  hasStaffingShortage,
  totalCost,
}) {
  const missingCount = Math.max(0, totalRequired - totalConfirmed);

  return (
    <section className="event-detail-kpi-row" aria-label="Thống kê tổng quan sự kiện">
      <div className="detail-kpi-card">
        <div className="ed-kpi-head">
          <span className="kpi-label">Số ca làm</span>
          <span className="ed-kpi-icon">
            <Layers size={15} aria-hidden="true" />
          </span>
        </div>
        <span className="kpi-value">{totalShifts}</span>
      </div>

      <div className="detail-kpi-card">
        <div className="ed-kpi-head">
          <span className="kpi-label">Cần tuyển</span>
          <span className="ed-kpi-icon">
            <Users size={15} aria-hidden="true" />
          </span>
        </div>
        <span className="kpi-value">{totalRequired}</span>
      </div>

      <div
        className={`detail-kpi-card ${
          hasStaffingShortage ? 'highlight-alert' : totalRequired > 0 && fillRate >= 100 ? 'highlight-green' : ''
        }`}
      >
        <div className="ed-kpi-head">
          <span className="kpi-label">Đã nhận ca</span>
          <span className={`ed-kpi-icon ${hasStaffingShortage ? 'is-alert' : 'is-success'}`}>
            {hasStaffingShortage ? (
              <AlertTriangle size={15} aria-hidden="true" />
            ) : (
              <UserCheck size={15} aria-hidden="true" />
            )}
          </span>
        </div>
        <span className={`kpi-value ${hasStaffingShortage ? 'text-alert' : ''}`}>
          {totalConfirmed} / {totalRequired}
        </span>
        {hasStaffingShortage && (
          <span className="kpi-sub text-alert-sub">Thiếu {missingCount}</span>
        )}
      </div>

      <div className="detail-kpi-card">
        <div className="ed-kpi-head">
          <span className="kpi-label">Chi phí nhân sự dự kiến</span>
          <span className="ed-kpi-icon is-emerald">
            <Wallet size={15} aria-hidden="true" />
          </span>
        </div>
        <span className="kpi-value text-emerald">
          {new Intl.NumberFormat('vi-VN').format(totalCost)} <small>đ</small>
        </span>
      </div>
    </section>
  );
}
