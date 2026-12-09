import { useMemo } from 'react';
import { CalendarPlus } from 'lucide-react';
import {
  EOOperationalAlerts,
  OverviewBudgetChart,
  OverviewBudgetSummary,
  OverviewEventsTable,
  OverviewRoleCostCard,
  buildEventsFinancialData,
  buildOperationalAlerts,
  buildRoleCostBreakdown,
  computeFinancialTotals,
} from './overview';
import './EODashboard.css';

/**
 * EOOverviewAnalytics
 * Operational alerts, budget summary, analytics charts, and event performance table.
 */
export default function EOOverviewAnalytics({
  events = [],
  payments = [],
  onSelectEvent,
  onNavigatePayments,
  onCreateEvent,
}) {
  const eventsFinancialData = useMemo(
    () => buildEventsFinancialData(events),
    [events]
  );

  const totalSummary = useMemo(
    () => computeFinancialTotals(eventsFinancialData),
    [eventsFinancialData]
  );

  const roleCostBreakdown = useMemo(
    () => buildRoleCostBreakdown(events),
    [events]
  );

  const operationalAlerts = useMemo(
    () => buildOperationalAlerts({ events, payments }),
    [events, payments]
  );

  if (eventsFinancialData.length === 0) {
    return (
      <div className="eod-empty-card">
        <div className="eod-empty-icon">
          <CalendarPlus size={24} aria-hidden="true" />
        </div>
        <h3>Chưa có dữ liệu vận hành &amp; ngân sách</h3>
        <p>
          Khi bạn tạo và đăng tuyển sự kiện, hệ thống sẽ tổng hợp tiến độ nhân sự, cảnh báo vận hành và cơ cấu chi phí tại đây.
        </p>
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
      <EOOperationalAlerts
        alerts={operationalAlerts}
        onSelectEvent={onSelectEvent}
        onNavigatePayments={onNavigatePayments}
      />

      <section aria-labelledby="eo-budget-title" className="eod-section-block">
        <div className="eod-section-header">
          <h2 id="eo-budget-title" className="eod-section-title">
            <span className="eod-section-accent" aria-hidden="true" />
            <span>Tình hình ngân sách &amp; đối soát thù lao</span>
          </h2>
        </div>

        <OverviewBudgetSummary
          summary={totalSummary}
          eventsCount={eventsFinancialData.length}
        />
      </section>

      <section aria-label="Phân tích ngân sách và chi phí" className="eod-charts-grid">
        <OverviewBudgetChart
          eventsFinancialData={eventsFinancialData}
          totalPaidAmount={totalSummary.totalPaidAmount}
          onSelectEvent={onSelectEvent}
        />
        <OverviewRoleCostCard roleCostBreakdown={roleCostBreakdown} />
      </section>

      <OverviewEventsTable
        eventsFinancialData={eventsFinancialData}
        onSelectEvent={onSelectEvent}
      />
    </div>
  );
}
