import { ArrowRight, Calendar, CheckCircle2, Users, Wallet } from 'lucide-react';
import { formatVndWhole } from './overview';
import './EODashboard.css';

export default function EOMetricsGrid({ metrics, onOpenActiveEventDetail }) {
  const {
    totalEvents = 0,
    activeEventsCount = 0,
    totalRequiredWorkers = 0,
    totalConfirmedWorkers = 0,
    totalEstimatedCost = 0,
    fillRate = 0,
  } = metrics || {};

  const clampedFill = Math.min(100, Math.max(0, fillRate));
  const shortage = Math.max(0, totalRequiredWorkers - totalConfirmedWorkers);

  return (
    <section className="eod-metrics-grid" aria-label="Chỉ số vận hành tổng quan">
      {/* 1. Total Events */}
      <article className="eod-metric-card">
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Tổng sự kiện</span>
            <span className="eod-metric-icon is-blue" aria-hidden="true">
              <Calendar size={17} />
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">{totalEvents}</span>
            {activeEventsCount > 0 && (
              <span className="eod-metric-pill is-emerald">
                {activeEventsCount} đang mở
              </span>
            )}
          </div>
        </div>

        <div className="eod-metric-footer">
          {activeEventsCount > 0 && onOpenActiveEventDetail ? (
            <button
              type="button"
              className="eod-metric-link"
              onClick={onOpenActiveEventDetail}
            >
              <span>Xem sự kiện đang hoạt động</span>
              <ArrowRight size={14} aria-hidden="true" />
            </button>
          ) : (
            <span>Sự kiện không bao gồm bản đã hủy</span>
          )}
        </div>
      </article>

      {/* 2. Required Workforce */}
      <article className="eod-metric-card">
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Nhu cầu nhân sự</span>
            <span className="eod-metric-icon is-cyan" aria-hidden="true">
              <Users size={17} />
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">{totalRequiredWorkers}</span>
            {shortage > 0 ? (
              <span className="eod-metric-pill is-amber">Thiếu {shortage}</span>
            ) : (
              totalRequiredWorkers > 0 && (
                <span className="eod-metric-pill is-emerald">Đã đủ</span>
              )
            )}
          </div>
        </div>

        <div className="eod-metric-footer">
          <span>Tổng vị trí cần tuyển trên các ca</span>
        </div>
      </article>

      {/* 3. Confirmed Workers (fraction of required positions) */}
      <article className="eod-metric-card">
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Nhân sự đã chốt</span>
            <span className="eod-metric-icon is-emerald" aria-hidden="true">
              <CheckCircle2 size={17} />
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">
              {totalConfirmedWorkers}
              <span className="eod-metric-denom">/{totalRequiredWorkers}</span>
            </span>
            <span className="eod-metric-pill is-blue">{clampedFill}% lấp đầy</span>
          </div>

          <div className="eod-metric-progress-track" aria-hidden="true">
            <div
              className="eod-metric-progress-fill"
              style={{ width: `${clampedFill}%` }}
            />
          </div>
        </div>

        <div className="eod-metric-footer">
          <span>Vị trí đã xác nhận tham gia</span>
        </div>
      </article>

      {/* 4. Estimated Workforce Budget */}
      <article className="eod-metric-card">
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Dự toán ngân sách</span>
            <span className="eod-metric-icon is-indigo" aria-hidden="true">
              <Wallet size={17} />
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number is-currency">
              {formatVndWhole(totalEstimatedCost, '0 đ')}
            </span>
          </div>
        </div>

        <div className="eod-metric-footer">
          <span>Tổng thù lao dự kiến toàn bộ ca</span>
        </div>
      </article>
    </section>
  );
}
