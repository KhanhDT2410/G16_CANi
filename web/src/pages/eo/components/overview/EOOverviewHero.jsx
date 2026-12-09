import { ArrowRight, Plus } from 'lucide-react';
import { getDynamicEventStatus, getEventUnderstaffedSummary } from '../../utils/eventHelpers';
import '../EODashboard.css';

export default function EOOverviewHero({
  displayName = 'Ban Tổ Chức',
  events = [],
  metrics = {},
  onCreateEvent,
  onViewEvents,
}) {
  const activeCount = (events || []).filter((evt) => {
    if (!evt || evt.status === 'CANCELLED') return false;
    const code = getDynamicEventStatus(evt).code;
    return code === 'IN_PROGRESS' || code === 'RECRUITING' || code === 'READY';
  }).length;

  const urgentCount = (events || []).filter(
    (evt) => evt && evt.status !== 'CANCELLED' && getEventUnderstaffedSummary(evt).count > 0
  ).length;

  const confirmed = metrics?.totalConfirmedWorkers ?? 0;
  const required = metrics?.totalRequiredWorkers ?? 0;

  let summaryText = 'Theo dõi tiến độ nhân sự, ngân sách dự toán và lịch điều hành theo thời gian thực.';
  if ((events || []).filter((e) => e?.status !== 'CANCELLED').length > 0) {
    summaryText = `${activeCount} sự kiện đang vận hành · Đã chốt ${confirmed}/${required} vị trí nhân sự${
      urgentCount > 0 ? ` · ${urgentCount} sự kiện cần bổ sung gấp` : ''
    }.`;
  }

  return (
    <section className="eod-hero" aria-labelledby="eo-overview-title">
      <div className="eod-hero-copy">
        <span className="eod-hero-greeting">Xin chào, {displayName}</span>
        <h1 id="eo-overview-title" className="eod-hero-title">
          Tổng quan điều hành
        </h1>
        <p className="eod-hero-summary">{summaryText}</p>
      </div>

      <div className="eod-hero-actions">
        <button type="button" className="eod-hero-primary" onClick={onCreateEvent}>
          <Plus size={16} strokeWidth={2.4} />
          <span>Tạo sự kiện</span>
        </button>
        <button type="button" className="eod-hero-secondary" onClick={onViewEvents}>
          <span>Xem sự kiện</span>
          <ArrowRight size={15} />
        </button>
      </div>
    </section>
  );
}
