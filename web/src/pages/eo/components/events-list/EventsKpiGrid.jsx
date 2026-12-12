import { Calendar, Activity, UserPlus, CheckCircle2 } from 'lucide-react';

export default function EventsKpiGrid({ stats }) {
  const {
    nonCancelled,
    statusCounts,
    totalConfirmed,
    totalRequired,
    fillRate,
    understaffedEventsCount,
  } = stats;

  const cards = [
    {
      key: 'managed',
      label: 'Sự kiện đang quản lý',
      value: nonCancelled.length,
      subText: `${statusCounts.DRAFT} bản nháp · ${statusCounts.COMPLETED} đã kết thúc`,
      icon: Calendar,
      tone: 'primary',
    },
    {
      key: 'ongoing',
      label: 'Đang diễn ra',
      value: statusCounts.IN_PROGRESS,
      subText:
        statusCounts.IN_PROGRESS > 0
          ? 'Sự kiện đang diễn ra'
          : 'Chưa có sự kiện đang diễn ra',
      icon: Activity,
      tone: 'cyan',
    },
    {
      key: 'recruiting',
      label: 'Đang tìm nhân sự',
      value: statusCounts.RECRUITING,
      subText:
        understaffedEventsCount > 0
          ? `${understaffedEventsCount} sự kiện thiếu người sát giờ`
          : `${statusCounts.READY} sự kiện đã đủ người`,
      icon: UserPlus,
      tone: understaffedEventsCount > 0 ? 'warning' : 'blue',
      highlightWarn: understaffedEventsCount > 0,
    },
    {
      key: 'fill-rate',
      label: 'Vị trí đã có người',
      value: `${fillRate}%`,
      subText: `${totalConfirmed}/${totalRequired} vị trí cần tuyển`,
      icon: CheckCircle2,
      tone: 'success',
    },
  ];

  return (
    <section className="ev-kpi-grid" aria-label="Tổng quan sự kiện">
      {cards.map((card) => {
        const Icon = card.icon;
        return (
          <article
            key={card.key}
            className={`ev-kpi-card ${card.highlightWarn ? 'is-attention' : ''}`}
          >
            <div className="ev-kpi-top">
              <span className="ev-kpi-label">{card.label}</span>
              <span className={`ev-kpi-icon is-${card.tone}`} aria-hidden="true">
                <Icon size={17} strokeWidth={2} />
              </span>
            </div>
            <div className="ev-kpi-value">{card.value}</div>
            <div className={`ev-kpi-sub ${card.highlightWarn ? 'is-warn' : ''}`}>
              {card.subText}
            </div>
          </article>
        );
      })}
    </section>
  );
}
