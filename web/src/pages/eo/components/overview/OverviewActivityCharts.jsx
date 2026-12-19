import { useMemo, useState } from 'react';
import { BarChart3 } from 'lucide-react';
import { formatCompactCurrency, formatCurrencyVnd } from './overviewHelpers';

function computeIntegerMax(values) {
  const maxVal = Math.max(0, ...values);
  if (maxVal === 0) return 0;
  if (maxVal <= 4) return 4;
  return Math.ceil(maxVal / 4) * 4;
}

function computeCurrencyMax(values) {
  const maxVal = Math.max(0, ...values);
  if (maxVal === 0) return 0;
  const step = 10 ** Math.floor(Math.log10(maxVal)) / 2;
  return Math.ceil(maxVal / step) * step;
}

const TICK_RATIOS = [1, 0.75, 0.5, 0.25, 0];

export default function OverviewActivityCharts({
  timeline,
  range,
  rangeOptions = [],
  onRangeChange,
}) {
  const [hoveredKey, setHoveredKey] = useState(null);

  const {
    buckets = [],
    totalCreatedEvents = 0,
    totalConfirmedPaid = 0,
    windowLabel = '',
  } = timeline || {};

  const eventMax = useMemo(
    () => computeIntegerMax(buckets.map((item) => Number(item.eventsCount) || 0)),
    [buckets]
  );

  const paidMax = useMemo(
    () => computeCurrencyMax(buckets.map((item) => Number(item.paidAmount) || 0)),
    [buckets]
  );

  const hasData = eventMax > 0 || paidMax > 0;

  return (
    <div className="eod-panel-card">
      <div className="eod-panel-head eod-dual-head">
        <div className="eod-dual-title-block">
          <h3 className="eod-panel-title">Hoạt động &amp; Thanh toán</h3>
          <p className="eod-panel-sub">
            {windowLabel} • Chỉ tính tiền đã xác nhận
          </p>
        </div>

        <div className="eod-dual-controls">
          {rangeOptions.length > 0 && (
            <select
              className="eod-table-select eod-range-select"
              aria-label="Chọn khung thời gian thống kê"
              value={range}
              onChange={(e) => onRangeChange?.(e.target.value)}
            >
              {rangeOptions.map((opt) => (
                <option key={opt.key} value={opt.key}>
                  {opt.label}
                </option>
              ))}
            </select>
          )}
        </div>
      </div>

      <div className="eod-chart-legend eod-dual-legend">
        <span className="eod-legend-item">
          <span className="eod-legend-dot is-budget" aria-hidden="true" />
          <span>Sự kiện tạo mới ({totalCreatedEvents})</span>
        </span>
        <span className="eod-legend-item">
          <span className="eod-legend-dot is-paid" aria-hidden="true" />
          <span>Đã trả ({formatCurrencyVnd(totalConfirmedPaid)})</span>
        </span>
      </div>

      {!hasData ? (
        <div className="eod-panel-empty">
          <BarChart3 size={24} aria-hidden="true" />
          <strong>Chưa có sự kiện hoặc thanh toán trong kỳ</strong>
        </div>
      ) : (
        <div className="eod-chart-canvas is-dual">
          <div className="eod-chart-gridlines is-dual" aria-hidden="true">
            {TICK_RATIOS.map((ratio) => {
              const pct = ratio * 100;
              const eventTick = eventMax > 0 ? Math.round(eventMax * ratio) : 0;
              const paidTick = paidMax > 0 ? formatCompactCurrency(paidMax * ratio) : '0 đ';

              return (
                <div
                  key={pct}
                  className={`eod-chart-gridline ${pct === 0 ? 'is-zero' : ''}`}
                  style={{ top: `${100 - pct}%` }}
                >
                  <span className="eod-chart-y-label is-left-axis">{eventTick}</span>
                  <span className="eod-chart-y-label is-right-axis">{paidTick}</span>
                </div>
              );
            })}
          </div>

          <div className="eod-chart-bars-wrap">
            {buckets.map((bucket) => {
              const eventsVal = Number(bucket.eventsCount) || 0;
              const paidVal = Number(bucket.paidAmount) || 0;
              const eventHeight =
                eventsVal > 0 && eventMax > 0
                  ? Math.max(4, (eventsVal / eventMax) * 100)
                  : 0;
              const paidHeight =
                paidVal > 0 && paidMax > 0
                  ? Math.max(4, (paidVal / paidMax) * 100)
                  : 0;
              const isHovered = hoveredKey === bucket.key;

              return (
                <div
                  key={bucket.key}
                  className={`eod-chart-group is-static ${isHovered ? 'is-hovered' : ''}`}
                  tabIndex={0}
                  onMouseEnter={() => setHoveredKey(bucket.key)}
                  onMouseLeave={() => setHoveredKey(null)}
                  onFocus={() => setHoveredKey(bucket.key)}
                  onBlur={() => setHoveredKey(null)}
                  aria-label={`${bucket.tooltipLabel}: ${eventsVal} sự kiện tạo mới, ${formatCurrencyVnd(paidVal)} đã trả`}
                >
                  {isHovered && (
                    <div className="eod-chart-tooltip" role="tooltip">
                      <div className="eod-tooltip-title">{bucket.tooltipLabel}</div>
                      <div className="eod-tooltip-row">
                        <span>Sự kiện tạo mới:</span>
                        <strong className="is-primary">{eventsVal} sự kiện</strong>
                      </div>
                      <div className="eod-tooltip-row">
                        <span>Đã xác nhận thanh toán:</span>
                        <strong className="is-success">{formatCurrencyVnd(paidVal)}</strong>
                      </div>
                    </div>
                  )}

                  <div className="eod-chart-bars-pair is-dual">
                    <div
                      className="eod-dual-bar is-budget"
                      style={{ height: `${eventHeight}%` }}
                    />
                    <div
                      className="eod-dual-bar is-paid"
                      style={{ height: `${paidHeight}%` }}
                    />
                  </div>

                  <div className="eod-chart-x-axis">
                    <span className="eod-chart-x-name">{bucket.label}</span>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
