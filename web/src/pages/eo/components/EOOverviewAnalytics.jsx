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
  isActiveOverviewEvent,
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

  const activeFinancialData = useMemo(
    () => eventsFinancialData.filter(isActiveOverviewEvent),
    [eventsFinancialData]
  );

  const totalSummary = useMemo(
    () => computeFinancialTotals(activeFinancialData),
    [activeFinancialData]
  );

  const roleCostBreakdown = useMemo(
    () => buildRoleCostBreakdown(events.filter(isActiveOverviewEvent)),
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
        <h3>Chưa có dữ liệu sự kiện</h3>
        <p>Tạo sự kiện đầu tiên để theo dõi nhân sự và ngân sách.</p>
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
            <span>Ngân sách &amp; Thanh toán</span>
          </h2>
        </div>

        <OverviewBudgetSummary
          summary={totalSummary}
          eventsCount={activeFinancialData.length}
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
