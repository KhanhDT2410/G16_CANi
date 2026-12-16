import {
  getDynamicEventStatus,
  getEventUnderstaffedSummary,
  resolveEventEstimatedCost,
  formatVndWhole,
} from '../../utils/eventHelpers';

/**
 * Format compact event date-time range for table cells.
 */
export function formatEventTimeWindow(evt) {
  const startRaw = evt?.startTime || evt?.eventDate;
  const endRaw = evt?.endTime;
  if (!startRaw) return 'Chưa có lịch';

  const start = new Date(startRaw);
  if (Number.isNaN(start.getTime())) return 'Chưa có lịch';

  const startDate = start.toLocaleDateString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  });
  const startTime = start.toLocaleTimeString('vi-VN', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });

  if (!endRaw) return `${startTime} · ${startDate}`;
  const end = new Date(endRaw);
  if (Number.isNaN(end.getTime())) return `${startTime} · ${startDate}`;

  const endDate = end.toLocaleDateString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  });
  const endTime = end.toLocaleTimeString('vi-VN', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });

  if (startDate === endDate) {
    return `${startTime}–${endTime} · ${startDate}`;
  }
  return `${startTime} ${startDate} – ${endTime} ${endDate}`;
}

/**
 * Derive dashboard KPIs and status tab counts from real allEvents list.
 */
export function computeEventDashboardStats(allEvents = []) {
  const nonCancelled = allEvents.filter((e) => e.status !== 'CANCELLED');
  const sevenDaysAgoMs = Date.now() - 7 * 24 * 60 * 60 * 1000;
  const cancelledEvents = allEvents.filter((e) => {
    if (e.status !== 'CANCELLED') return false;
    const rawTime = e.updatedAt || e.cancelledAt || e.endTime || e.createdAt;
    if (!rawTime) return true;
    const ts = new Date(rawTime).getTime();
    return Number.isNaN(ts) || ts >= sevenDaysAgoMs;
  });

  const statusCounts = {
    ALL: nonCancelled.length,
    IN_PROGRESS: 0,
    RECRUITING: 0,
    READY: 0,
    DRAFT: 0,
    COMPLETED: 0,
  };

  let totalRequired = 0;
  let totalConfirmed = 0;
  let understaffedEventsCount = 0;

  nonCancelled.forEach((evt) => {
    const dyn = getDynamicEventStatus(evt);
    if (dyn.code === 'DRAFT' || dyn.code === 'DRAFT_EXPIRED') {
      statusCounts.DRAFT += 1;
    } else if (statusCounts[dyn.code] !== undefined) {
      statusCounts[dyn.code] += 1;
    }

    totalRequired += Number(evt.totalRequiredWorkers || 0);
    totalConfirmed += Number(evt.totalConfirmedWorkers || 0);

    const understaffed = getEventUnderstaffedSummary(evt);
    if (understaffed.count > 0) {
      understaffedEventsCount += 1;
    }
  });

  const fillRate = totalRequired > 0 ? Math.round((totalConfirmed / totalRequired) * 100) : 0;

  const cancelledShifts = [];
  nonCancelled.forEach((evt) => {
    (evt.shifts || []).forEach((sh) => {
      if (sh.status === 'CANCELLED') {
        cancelledShifts.push({
          ...sh,
          eventName: evt.name,
          eventId: evt.eventId,
          eventObj: evt,
        });
      }
    });
  });

  return {
    nonCancelled,
    cancelledEvents,
    cancelledShifts,
    statusCounts,
    totalRequired,
    totalConfirmed,
    fillRate,
    understaffedEventsCount,
  };
}

/**
 * Map dynamic event status to StatusBadge tone.
 */
export function mapEventStatusTone(dynStatus) {
  switch (dynStatus?.code) {
    case 'IN_PROGRESS':
      return 'info';
    case 'READY':
      return 'success';
    case 'RECRUITING':
      return 'primary';
    case 'DRAFT_EXPIRED':
    case 'CANCELLED':
      return 'danger';
    case 'DRAFT':
      return 'warning';
    case 'COMPLETED':
    default:
      return 'neutral';
  }
}

export function getShortEventCode(eventId) {
  if (!eventId) return '—';
  const str = String(eventId);
  return str.length > 8 ? str.slice(0, 8).toUpperCase() : str.toUpperCase();
}

export { formatVndWhole, resolveEventEstimatedCost };
