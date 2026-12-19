import { Layers } from 'lucide-react';
import { formatCurrencyVnd } from './overviewHelpers';

export default function OverviewRoleCostCard({ roleCostBreakdown = [] }) {
  return (
    <div className="eod-panel-card">
      <div className="eod-panel-head">
        <div>
          <h3 className="eod-panel-title">Chi phí theo vị trí</h3>
          <p className="eod-panel-sub">Theo các sự kiện đã xuất bản</p>
        </div>
        <span className="eod-role-count-pill">{roleCostBreakdown.length} vị trí</span>
      </div>

      {roleCostBreakdown.length === 0 ? (
        <div className="eod-panel-empty">
          <Layers size={24} aria-hidden="true" />
          <strong>Chưa có dữ liệu vị trí</strong>
        </div>
      ) : (
        <div className="eod-role-list">
          {roleCostBreakdown.map((item) => (
            <div key={item.role} className="eod-role-item">
              <div className="eod-role-row">
                <div className="eod-role-left">
                  <span
                    className="eod-role-dot"
                    style={{ backgroundColor: item.color }}
                    aria-hidden="true"
                  />
                  <span className="eod-role-name">{item.role}</span>
                  <span className="eod-role-workers">{item.totalWorkers} người</span>
                </div>
                <div className="eod-role-right">
                  <span className="eod-role-cost">{formatCurrencyVnd(item.totalCost)}</span>
                  <span className="eod-role-percent">{item.percent}%</span>
                </div>
              </div>

              <div className="eod-role-track" aria-hidden="true">
                <div
                  className="eod-role-fill"
                  style={{
                    width: `${Math.min(100, Math.max(4, item.percent))}%`,
                    backgroundColor: item.color,
                  }}
                />
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
