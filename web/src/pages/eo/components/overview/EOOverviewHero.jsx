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

  let summaryText = `${activeCount} sự kiện đang hoạt động · ${confirmed}/${required} vị trí đã có người`;
  if ((events || []).filter((e) => e?.status !== 'CANCELLED').length === 0) {
    summaryText = 'Chưa có sự kiện nào.';
  } else if (urgentCount > 0) {
    summaryText += ` · ${urgentCount} sự kiện thiếu người sát giờ`;
  }

  return (
    <section className="eod-hero" aria-labelledby="eo-overview-title">
      <div className="eod-hero-copy">
        <span className="eod-hero-greeting">{displayName}</span>
        <h1 id="eo-overview-title" className="eod-hero-title">
          Tổng quan sự kiện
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
