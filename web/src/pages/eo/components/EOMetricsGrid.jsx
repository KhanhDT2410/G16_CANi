import './EODashboard.css';

export default function EOMetricsGrid({ metrics, onOpenActiveEventDetail }) {
  const { totalEvents, activeEventsCount, totalRequiredWorkers, totalConfirmedWorkers, fillRate } = metrics || {};

  const safeEvents = totalEvents ?? 0;
  const safeActive = activeEventsCount ?? 0;
  const safeRequired = totalRequiredWorkers ?? 0;
  const safeConfirmed = totalConfirmedWorkers ?? 0;
  const safeFillRate = fillRate ?? 0;

  return (
    <section className="eod-metrics-grid" aria-label="Chỉ số vận hành tổng quan">
      {/* 1. Tổng sự kiện */}
      <div className="eod-metric-card">
        <div className="eod-metric-glow is-blue" aria-hidden="true" />
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Tổng sự kiện</span>
            <span className="eod-metric-icon is-blue" aria-hidden="true">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1">
                <rect x="3" y="4" width="18" height="18" rx="2" ry="2" />
                <line x1="16" y1="2" x2="16" y2="6" />
                <line x1="8" y1="2" x2="8" y2="6" />
                <line x1="3" y1="10" x2="21" y2="10" />
              </svg>
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">{safeEvents}</span>
            {safeActive > 0 && (
              <span className="eod-metric-pill is-emerald">{safeActive} Đang hoạt động</span>
            )}
          </div>
        </div>

        <div className="eod-metric-footer">
          {safeActive > 0 && onOpenActiveEventDetail ? (
            <button type="button" className="eod-metric-link" onClick={onOpenActiveEventDetail}>
              <span>Xem sự kiện đang hoạt động</span>
              <span aria-hidden="true">&rarr;</span>
            </button>
          ) : (
            <span>Sự kiện trên hệ thống</span>
          )}
        </div>
      </div>

      {/* 2. Nhu cầu nhân sự */}
      <div className="eod-metric-card">
        <div className="eod-metric-glow is-cyan" aria-hidden="true" />
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Nhu cầu nhân sự</span>
            <span className="eod-metric-icon is-cyan" aria-hidden="true">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1">
                <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                <path d="M16 3.13a4 4 0 0 1 0 7.75" />
              </svg>
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">{safeRequired}</span>
          </div>
        </div>

        <div className="eod-metric-footer">
          <span>Tổng nhu cầu các ca</span>
        </div>
      </div>

      {/* 3. Nhân sự đã chốt ca */}
      <div className="eod-metric-card">
        <div className="eod-metric-glow is-emerald" aria-hidden="true" />
        <div className="eod-metric-body">
          <div className="eod-metric-head">
            <span className="eod-metric-label">Nhân sự đã chốt ca</span>
            <span className="eod-metric-icon is-emerald" aria-hidden="true">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1">
                <path d="M22 11.08V12a10 10 0 1 1-5.93-9.14" />
                <polyline points="22 4 12 14.01 9 11.01" />
              </svg>
            </span>
          </div>

          <div className="eod-metric-value-row">
            <span className="eod-metric-number">{safeConfirmed}</span>
            <span className="eod-metric-pill is-blue">Tỷ lệ lấp đầy: {safeFillRate}%</span>
          </div>

          <div className="eod-metric-progress-track" aria-hidden="true">
            <div
              className="eod-metric-progress-fill"
              style={{ width: `${Math.min(100, Math.max(0, safeFillRate))}%` }}
            />
          </div>
        </div>

        <div className="eod-metric-footer">
          <span>Nhân sự đã xác nhận tham gia</span>
        </div>
      </div>
    </section>
  );
}
