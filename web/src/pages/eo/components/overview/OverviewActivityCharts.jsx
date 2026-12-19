import { useMemo, useState } from 'react';
import { CalendarPlus, Wallet } from 'lucide-react';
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

function buildTicks(maxVal) {
  return [1, 0.75, 0.5, 0.25, 0].map((ratio) => ({
    percent: ratio * 100,
    val: maxVal * ratio,
  }));
}

function TimelineBarCard({
  title,
  subtitle,
  badgeText,
  buckets,
  valueKey,
  toneClass,
  emptyIcon,
  emptyTitle,
  computeMax,
  formatTick,
  formatValue,
}) {
  const [hoveredKey, setHoveredKey] = useState(null);

  const chartMax = useMemo(
    () => computeMax(buckets.map((item) => Number(item[valueKey]) || 0)),
    [buckets, valueKey, computeMax]
  );

  const yTicks = useMemo(() => buildTicks(chartMax), [chartMax]);

  return (
    <div className="eod-panel-card">
      <div className="eod-panel-head">
        <div>
          <h3 className="eod-panel-title">{title}</h3>
          {subtitle && <p className="eod-panel-sub">{subtitle}</p>}
        </div>
        <span className="eod-role-count-pill">{badgeText}</span>
      </div>

      {chartMax === 0 ? (
        <div className="eod-panel-empty">
          {emptyIcon}
          <strong>{emptyTitle}</strong>
        </div>
      ) : (
        <div className="eod-chart-canvas">
          <div className="eod-chart-gridlines" aria-hidden="true">
            {yTicks.map((tick) => (
              <div
                key={tick.percent}
                className={`eod-chart-gridline ${tick.percent === 0 ? 'is-zero' : ''}`}
                style={{ top: `${100 - tick.percent}%` }}
              >
                <span className="eod-chart-y-label">{formatTick(tick.val)}</span>
              </div>
            ))}
          </div>

          <div className="eod-chart-bars-wrap">
            {buckets.map((bucket) => {
              const val = Number(bucket[valueKey]) || 0;
              const heightPct = val > 0 ? Math.max(4, (val / chartMax) * 100) : 0;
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
                  aria-label={`${bucket.tooltipLabel}: ${formatValue(val)}`}
                >
                  {isHovered && (
                    <div className="eod-chart-tooltip" role="tooltip">
                      <div className="eod-tooltip-title">{bucket.tooltipLabel}</div>
                      <div className="eod-tooltip-row">
                        <span>{title}:</span>
                        <strong className={toneClass === 'is-paid' ? 'is-success' : ''}>
                          {formatValue(val)}
                        </strong>
                      </div>
                    </div>
                  )}

                  <div className="eod-chart-bars-pair">
                    <div
                      className={`eod-timeline-bar ${toneClass}`}
                      style={{ height: `${heightPct}%` }}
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

export default function OverviewActivityCharts({ timeline }) {
  const {
    buckets = [],
    totalCreatedEvents = 0,
    totalConfirmedPaid = 0,
    windowLabel = '',
  } = timeline || {};

  return (
    <div className="eod-charts-grid">
      <TimelineBarCard
        title="Sự kiện tạo mới"
        subtitle={windowLabel}
        badgeText={`${totalCreatedEvents} sự kiện`}
        buckets={buckets}
        valueKey="eventsCount"
        toneClass="is-budget"
        emptyIcon={<CalendarPlus size={24} aria-hidden="true" />}
        emptyTitle="Chưa có sự kiện tạo mới trong kỳ"
        computeMax={computeIntegerMax}
        formatTick={(val) => `${Math.round(val)}`}
        formatValue={(val) => `${val} sự kiện`}
      />

      <TimelineBarCard
        title="Số tiền đã trả"
        subtitle={`${windowLabel} • Đã xác nhận thanh toán`}
        badgeText={formatCurrencyVnd(totalConfirmedPaid)}
        buckets={buckets}
        valueKey="paidAmount"
        toneClass="is-paid"
        emptyIcon={<Wallet size={24} aria-hidden="true" />}
        emptyTitle="Chưa có khoản xác nhận thanh toán trong kỳ"
        computeMax={computeCurrencyMax}
        formatTick={formatCompactCurrency}
        formatValue={formatCurrencyVnd}
      />
    </div>
  );
}
