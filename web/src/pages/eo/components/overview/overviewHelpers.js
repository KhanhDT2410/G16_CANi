import {
  getDynamicEventStatus,
  getEventUnderstaffedSummary,
  resolveEventEstimatedCost,
  formatVndWhole,
} from '../../utils/eventHelpers';

export const ROLE_PALETTE = [
  '#5B86E5',
  '#0891B2',
  '#3B82F6',
  '#10B981',
  '#6366F1',
  '#64748B',
];

export function formatCurrencyVnd(val) {
  return `${new Intl.NumberFormat('vi-VN').format(Math.round(val || 0))} đ`;
}

export function formatCompactCurrency(val) {
  if (!val || val <= 0) return '0 đ';
  if (val >= 1_000_000_000) {
    const b = val / 1_000_000_000;
    return `${b % 1 === 0 ? b : b.toFixed(1)} Tỷ`;
  }
  if (val >= 1_000_000) {
    const m = val / 1_000_000;
    return `${m % 1 === 0 ? m : m.toFixed(1)} Tr`;
  }
  if (val >= 1_000) {
    return `${Math.round(val / 1_000)}k`;
  }
  return `${Math.round(val)} đ`;
}

export const INACTIVE_OVERVIEW_STATUSES = new Set([
  'CANCELLED',
  'DRAFT',
  'DRAFT_EXPIRED',
  'COMPLETED',
]);

export function isActiveOverviewEvent(itemOrEvent) {
  if (!itemOrEvent) return false;
  if (itemOrEvent.status === 'CANCELLED') return false;
  const code =
    itemOrEvent.dynamicStatus?.code || getDynamicEventStatus(itemOrEvent).code;
  return !INACTIVE_OVERVIEW_STATUSES.has(code);
}

export function isPendingPaymentItem(p) {
  if (!p || p.status === 'CONFIRMED_FULL') return false;
  if (
    p.status === 'DECLARED_PENDING_WORKER' ||
    p.status === 'CONFIRMED_PARTIAL' ||
    p.status === 'DISPUTED'
  ) {
    return true;
  }
  const assignmentStatus = String(p.assignmentStatus || '').toUpperCase();
  if (assignmentStatus === 'NO_SHOW' || assignmentStatus === 'CANCELLED') {
    return false;
  }
  if (assignmentStatus && assignmentStatus !== 'CHECKED_IN' && assignmentStatus !== 'COMPLETED') {
    return false;
  }
  if (Object.prototype.hasOwnProperty.call(p, 'checkinTime') && !p.checkinTime) {
    return false;
  }
  return true;
}

export function countPendingPayments(payments = []) {
  return (payments || []).filter(isPendingPaymentItem).length;
}

export function isPublishedOverviewEvent(evt) {
  return Boolean(evt && evt.status !== 'CANCELLED' && evt.status !== 'DRAFT');
}

export function buildEventsFinancialData(events = []) {
  return (events || [])
    .filter((e) => e && e.status !== 'CANCELLED')
    .sort(
      (a, b) =>
        new Date(b.createdAt || b.eventDate || 0) -
        new Date(a.createdAt || a.eventDate || 0)
    )
    .map((evt) => {
      const shifts = (evt.shifts || []).filter((s) => s.status !== 'CANCELLED');
      const totalReq = Number(evt.totalRequiredWorkers) || 0;
      const totalConf = Number(evt.totalConfirmedWorkers) || 0;
      const estimatedBudget = resolveEventEstimatedCost(evt);
      const paidAmount = evt.totalPaid ? Number(evt.totalPaid) : 0;
      const remainingAmount = Math.max(0, estimatedBudget - paidAmount);
      const fillRate = totalReq > 0 ? Math.round((totalConf / totalReq) * 100) : 0;
      const dynamicStatus = getDynamicEventStatus(evt);
      const understaffed = getEventUnderstaffedSummary(evt);

      return {
        event: evt,
        eventId: evt.eventId,
        name: evt.name || 'Sự kiện không tên',
        eventDate: evt.startTime || evt.eventDate,
        venueAddress: evt.venueAddress || '',
        shiftsCount: evt.totalShifts ?? shifts.length,
        totalRequired: totalReq,
        totalConfirmed: totalConf,
        fillRate,
        estimatedBudget,
        paidAmount,
        remainingAmount,
        dynamicStatus,
        understaffedCount: understaffed.count,
      };
    });
}

export function computeFinancialTotals(eventsFinancialData = []) {
  const totalEstimatedBudget = eventsFinancialData.reduce(
    (sum, item) => sum + item.estimatedBudget,
    0
  );
  const totalPaidAmount = eventsFinancialData.reduce(
    (sum, item) => sum + item.paidAmount,
    0
  );
  const totalRemainingAmount = Math.max(0, totalEstimatedBudget - totalPaidAmount);
  const totalRequired = eventsFinancialData.reduce(
    (sum, item) => sum + item.totalRequired,
    0
  );
  const totalConfirmed = eventsFinancialData.reduce(
    (sum, item) => sum + item.totalConfirmed,
    0
  );
  const overallFillRate =
    totalRequired > 0 ? Math.round((totalConfirmed / totalRequired) * 100) : 0;

  return {
    totalEstimatedBudget,
    totalPaidAmount,
    totalRemainingAmount,
    totalRequired,
    totalConfirmed,
    overallFillRate,
  };
}

export function buildRoleCostBreakdown(events = []) {
  const map = {};
  (events || []).forEach((evt) => {
    if (!evt || evt.status === 'CANCELLED') return;
    (evt.shifts || []).forEach((sh) => {
      if (sh.status === 'CANCELLED') return;
      const role = sh.jobType || 'Nhân sự tổng hợp';
      const req = Number(sh.requiredWorkers) || 0;
      const cost = Number(sh.totalCost);
      if (sh.totalCost == null || !Number.isFinite(cost)) return;

      if (!map[role]) {
        map[role] = { role, totalCost: 0, totalWorkers: 0 };
      }
      map[role].totalCost += cost;
      map[role].totalWorkers += req;
    });
  });

  const list = Object.values(map).sort((a, b) => b.totalCost - a.totalCost);
  if (list.length === 0) return [];

  const totalCost = list.reduce((sum, item) => sum + item.totalCost, 0) || 1;
  return list.map((item, idx) => ({
    ...item,
    color: ROLE_PALETTE[idx % ROLE_PALETTE.length],
    percent: Math.round((item.totalCost / totalCost) * 100),
  }));
}

/**
 * Derive strictly real operational alerts from current events & payments state.
 */
export function buildOperationalAlerts({ events = [], payments = [] }) {
  const now = new Date();
  const in48Hours = now.getTime() + 48 * 60 * 60 * 1000;
  const activeEvents = (events || []).filter((e) => e && e.status !== 'CANCELLED');

  const understaffedEvents = [];
  const startingSoonEvents = [];
  const lowRecruitmentEvents = [];

  activeEvents.forEach((evt) => {
    const dyn = getDynamicEventStatus(evt);
    const understaffed = getEventUnderstaffedSummary(evt, now);
    if (understaffed.count > 0) {
      understaffedEvents.push({ evt, shiftsCount: understaffed.count });
    }

    const startRaw = evt.startTime || evt.eventDate;
    const startMs = startRaw ? new Date(startRaw).getTime() : NaN;
    if (
      dyn.code !== 'DRAFT' &&
      dyn.code !== 'DRAFT_EXPIRED' &&
      dyn.code !== 'COMPLETED' &&
      Number.isFinite(startMs) &&
      startMs > now.getTime() &&
      startMs <= in48Hours
    ) {
      startingSoonEvents.push(evt);
    }

    const req = Number(evt.totalRequiredWorkers || 0);
    const conf = Number(evt.totalConfirmedWorkers || 0);
    if (
      (dyn.code === 'RECRUITING' || dyn.code === 'IN_PROGRESS') &&
      req > 0 &&
      conf / req < 0.5
    ) {
      lowRecruitmentEvents.push(evt);
    }
  });

  const pendingPayments = (payments || []).filter(isPendingPaymentItem);

  const alerts = [];

  if (understaffedEvents.length > 0) {
    const firstEvt = understaffedEvents[0].evt;
    const totalUrgentShifts = understaffedEvents.reduce(
      (sum, item) => sum + item.shiftsCount,
      0
    );
    alerts.push({
      id: 'understaffed-urgent',
      severity: 'high',
      title: `${understaffedEvents.length} sự kiện thiếu nhân sự sát giờ`,
      detail: `${totalUrgentShifts} ca sắp diễn ra chưa đủ người (${firstEvt.name}).`,
      actionLabel: 'Điều phối',
      actionType: 'event',
      targetEvent: firstEvt,
    });
  }

  if (startingSoonEvents.length > 0) {
    const nextEvt = startingSoonEvents[0];
    alerts.push({
      id: 'starting-soon',
      severity: 'medium',
      title: `${startingSoonEvents.length} sự kiện bắt đầu trong 48h`,
      detail: nextEvt.name,
      actionLabel: 'Chi tiết',
      actionType: 'event',
      targetEvent: nextEvt,
    });
  }

  if (lowRecruitmentEvents.length > 0) {
    const lowEvt = lowRecruitmentEvents[0];
    alerts.push({
      id: 'low-fill-rate',
      severity: 'medium',
      title: `${lowRecruitmentEvents.length} sự kiện đạt dưới 50% chỉ tiêu`,
      detail: `${lowEvt.name}: ${lowEvt.totalConfirmedWorkers || 0}/${lowEvt.totalRequiredWorkers || 0} vị trí`,
      actionLabel: 'Xem tuyển',
      actionType: 'event',
      targetEvent: lowEvt,
    });
  }

  if (pendingPayments.length > 0) {
    alerts.push({
      id: 'outstanding-payments',
      severity: 'high',
      title: `${pendingPayments.length} khoản chưa hoàn tất thanh toán`,
      detail: '',
      actionLabel: 'Thanh toán',
      actionType: 'payments',
    });
  }

  return alerts;
}

export { formatVndWhole };
