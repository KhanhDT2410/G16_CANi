import { useMemo, useState } from 'react';
import { CalendarPlus } from 'lucide-react';
import {
  OVERVIEW_TIME_RANGE_LIST,
  OverviewActivityCharts,
  OverviewBudgetSummary,
  OverviewEventsTable,
  OverviewRoleCostCard,
  buildEventsFinancialData,
  buildOverviewTimelineSeries,
  buildRoleCostBreakdown,
  countPendingPayments,
  isActiveOverviewEvent,
  isPublishedOverviewEvent,
} from './overview';
import './EODashboard.css';

/**
 * EOOverviewAnalytics
 * Single 4-card KPI row, DAY/WEEK/MONTH dual activity charts, role cost breakdown,
 * and active events table (no drafts or completed events in the active table).
 */
export default function EOOverviewAnalytics({
  events = [],
  payments = [],
  onSelectEvent,
  onCreateEvent,
  onOpenPayments,
}) {
  const [range, setRange] = useState('WEEK');

  const eventsFinancialData = useMemo(
    () => buildEventsFinancialData(events),
    [events]
  );

  const activeFinancialData = useMemo(
    () => eventsFinancialData.filter(isActiveOverviewEvent),
    [eventsFinancialData]
  );

  const { completedEventsCount, draftEventsCount } = useMemo(() => {
    let completed = 0;
    let draft = 0;
    eventsFinancialData.forEach((item) => {
      const code = item.dynamicStatus?.code;
      if (code === 'COMPLETED') completed += 1;
      else if (code === 'DRAFT' || code === 'DRAFT_EXPIRED') draft += 1;
    });
    return { completedEventsCount: completed, draftEventsCount: draft };
  }, [eventsFinancialData]);

  const timeline = useMemo(
    () => buildOverviewTimelineSeries({ events, payments, range }),
    [events, payments, range]
  );

  const pendingPaymentsCount = useMemo(
    () => countPendingPayments(payments),
    [payments]
  );

  const roleCostBreakdown = useMemo(
    () => buildRoleCostBreakdown(events.filter(isPublishedOverviewEvent)),
    [events]
  );

  const scrollToActiveEvents = () => {
    const el = document.getElementById('eo-active-events-table');
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  if (eventsFinancialData.length === 0) {
    return (
      <div className="eod-empty-card">
        <div className="eod-empty-icon">
          <CalendarPlus size={24} aria-hidden="true" />
        </div>
        <h3>Chưa có dữ liệu sự kiện</h3>
        <p>Tạo sự kiện đầu tiên để theo dõi nhân sự và thanh toán.</p>
        {onCreateEvent && (
          <button type="button" className="eod-hero-primary" onClick={onCreateEvent}>
            <span>Tạo sự kiện đầu tiên</span>
          </button>
        )}
      </div>
    );
  }

  return (
    <div className="eod-analytics-section">
      <section aria-label="Tổng quan vận hành và thanh toán" className="eod-section-block">
        <OverviewBudgetSummary
          totalEvents={eventsFinancialData.length}
          completedEventsCount={completedEventsCount}
          draftEventsCount={draftEventsCount}
          activeEventsCount={activeFinancialData.length}
          confirmedPaidInRange={timeline.totalConfirmedPaid}
          windowLabel={timeline.windowLabel}
          pendingPaymentsCount={pendingPaymentsCount}
          onOpenActiveEvents={scrollToActiveEvents}
          onOpenPayments={onOpenPayments}
        />
      </section>

      <section aria-labelledby="eo-activity-title" className="eod-section-block">
        <div className="eod-section-header">
          <h2 id="eo-activity-title" className="eod-section-title">
            <span className="eod-section-accent" aria-hidden="true" />
            <span>Hoạt động &amp; Thanh toán theo thời gian</span>
          </h2>

          <div className="eod-range-toggle" role="tablist" aria-label="Chọn khung thời gian thống kê">
            {OVERVIEW_TIME_RANGE_LIST.map((opt) => {
              const active = range === opt.key;
              return (
                <button
                  key={opt.key}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  className={`eod-range-btn ${active ? 'is-active' : ''}`}
                  onClick={() => setRange(opt.key)}
                >
                  {opt.label}
                </button>
              );
            })}
          </div>
        </div>

        <OverviewActivityCharts timeline={timeline} />
      </section>

      <section aria-label="Chi phí theo vị trí">
        <OverviewRoleCostCard roleCostBreakdown={roleCostBreakdown} />
      </section>

      <div id="eo-active-events-table">
        <OverviewEventsTable
          eventsFinancialData={activeFinancialData}
          onSelectEvent={onSelectEvent}
        />
      </div>
    </div>
  );
}
