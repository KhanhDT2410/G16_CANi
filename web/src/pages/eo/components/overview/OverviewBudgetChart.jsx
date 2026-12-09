import { useMemo, useState } from 'react';
import { BarChart3, Info } from 'lucide-react';
import { formatCompactCurrency, formatCurrencyVnd } from './overviewHelpers';

export default function OverviewBudgetChart({
  eventsFinancialData = [],
  totalPaidAmount = 0,
  onSelectEvent,
}) {
  const [hoveredId, setHoveredId] = useState(null);

  const chartItems = useMemo(
    () => eventsFinancialData.slice(0, 5),
    [eventsFinancialData]
  );

  const chartMax = useMemo(() => {
    const maxVal = chartItems.reduce(
      (max, item) => Math.max(max, item.estimatedBudget, item.paidAmount),
      0
    );
    if (!maxVal) return 0;
    const step = 10 ** Math.floor(Math.log10(maxVal)) / 2;
    return Math.ceil(maxVal / step) * step;
  }, [chartItems]);

  const yTicks = useMemo(
    () => [
      { percent: 100, val: chartMax },
      { percent: 75, val: chartMax * 0.75 },
      { percent: 50, val: chartMax * 0.5 },
      { percent: 25, val: chartMax * 0.25 },
      { percent: 0, val: 0 },
    ],
    [chartMax]
  );

  return (
    <div className="eod-panel-card">
      <div className="eod-panel-head">
        <div>
          <h3 className="eod-panel-title">Ngân sách &amp; Chi trả theo sự kiện</h3>
          <p className="eod-panel-sub">
            Đối chiếu quỹ lương dự toán với khoản đã xác nhận thanh toán
          </p>
        </div>

        <div className="eod-chart-legend">
          <span className="eod-legend-item">
            <span className="eod-legend-dot is-budget" />
            <span>Dự toán</span>
          </span>
          <span className="eod-legend-item">
            <span className="eod-legend-dot is-paid" />
            <span>Đã xác nhận trả</span>
          </span>
        </div>
      </div>

      {chartMax === 0 ? (
        <div className="eod-panel-empty">
          <BarChart3 size={24} aria-hidden="true" />
          <strong>Chưa có dữ liệu ngân sách hoặc thanh toán</strong>
          <span>
            Khi sự kiện có ca làm việc và dự toán thù lao, biểu đồ so sánh sẽ hiển thị tại đây.
          </span>
        </div>
      ) : (
        <>
          {totalPaidAmount === 0 && (
            <div className="eod-chart-notice">
              <Info size={14} aria-hidden="true" />
              <span>
                Chưa có khoản quyết toán nào được xác nhận — biểu đồ đang hiển thị dự toán theo từng sự kiện.
              </span>
            </div>
          )}

          <div className="eod-chart-canvas">
            <div className="eod-chart-gridlines" aria-hidden="true">
              {yTicks.map((tick) => (
                <div
                  key={tick.percent}
                  className={`eod-chart-gridline ${tick.percent === 0 ? 'is-zero' : ''}`}
                  style={{ top: `${100 - tick.percent}%` }}
                >
                  <span className="eod-chart-y-label">
                    {formatCompactCurrency(tick.val)}
                  </span>
                </div>
              ))}
            </div>

            <div className="eod-chart-bars-wrap">
              {chartItems.map((item) => {
                const budgetPct = Math.max(
                  item.estimatedBudget > 0 ? 4 : 0,
                  (item.estimatedBudget / chartMax) * 100
                );
                const paidPct = Math.max(
                  item.paidAmount > 0 ? 4 : 0,
                  (item.paidAmount / chartMax) * 100
                );
                const isHovered = hoveredId === item.eventId;

                return (
                  <button
                    key={item.eventId}
                    type="button"
                    className={`eod-chart-group ${isHovered ? 'is-hovered' : ''}`}
                    onMouseEnter={() => setHoveredId(item.eventId)}
                    onMouseLeave={() => setHoveredId(null)}
                    onFocus={() => setHoveredId(item.eventId)}
                    onBlur={() => setHoveredId(null)}
                    onClick={() => onSelectEvent?.(item.event)}
                    aria-label={`${item.name}: Dự toán ${formatCurrencyVnd(
                      item.estimatedBudget
                    )}, Đã trả ${formatCurrencyVnd(item.paidAmount)}`}
                  >
                    {isHovered && (
                      <div className="eod-chart-tooltip" role="tooltip">
                        <div className="eod-tooltip-title">{item.name}</div>
                        <div className="eod-tooltip-row">
                          <span>Dự toán:</span>
                          <strong>{formatCurrencyVnd(item.estimatedBudget)}</strong>
                        </div>
                        <div className="eod-tooltip-row">
                          <span>Đã xác nhận trả:</span>
                          <strong className="is-success">
                            {formatCurrencyVnd(item.paidAmount)}
                          </strong>
                        </div>
                        <div className="eod-tooltip-row">
                          <span>Chờ đối soát:</span>
                          <strong className="is-warn">
                            {formatCurrencyVnd(item.remainingAmount)}
                          </strong>
                        </div>
                      </div>
                    )}

                    <div className="eod-chart-bars-pair">
                      <div
                        className="eod-bar-budget"
                        style={{ height: `${budgetPct}%` }}
                      />
                      <div
                        className="eod-bar-paid"
                        style={{ height: `${paidPct}%` }}
                      />
                    </div>

                    <div className="eod-chart-x-axis">
                      <span className="eod-chart-x-name">{item.name}</span>
                      <span
                        className={`eod-chart-x-badge ${
                          item.fillRate >= 100 ? 'is-full' : ''
                        }`}
                      >
                        {item.totalConfirmed}/{item.totalRequired} NS
                      </span>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>
        </>
      )}
    </div>
  );
}
