export const OVERVIEW_TIME_RANGES = {
  DAY: {
    key: 'DAY',
    label: 'Ngày',
    windowLabel: '7 ngày gần nhất',
    bucketCount: 7,
  },
  WEEK: {
    key: 'WEEK',
    label: 'Tuần',
    windowLabel: '8 tuần gần nhất',
    bucketCount: 8,
  },
  MONTH: {
    key: 'MONTH',
    label: 'Tháng',
    windowLabel: '6 tháng gần nhất',
    bucketCount: 6,
  },
};

export const OVERVIEW_TIME_RANGE_LIST = [
  OVERVIEW_TIME_RANGES.DAY,
  OVERVIEW_TIME_RANGES.WEEK,
  OVERVIEW_TIME_RANGES.MONTH,
];

const CONFIRMED_PAYMENT_STATUSES = new Set(['CONFIRMED_FULL', 'CONFIRMED_PARTIAL']);
const CONFIRMED_TX_STATUSES = new Set(['RECEIVED_FULL', 'RECEIVED_PARTIAL']);

function toValidDate(raw) {
  if (!raw) return null;
  const d = raw instanceof Date ? new Date(raw.getTime()) : new Date(raw);
  return Number.isNaN(d.getTime()) ? null : d;
}

function startOfDay(date) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function startOfIsoWeek(date) {
  const dayStart = startOfDay(date);
  const diffToMonday = (dayStart.getDay() + 6) % 7;
  dayStart.setDate(dayStart.getDate() - diffToMonday);
  return dayStart;
}

function pad2(num) {
  return String(num).padStart(2, '0');
}

function formatDayShort(date) {
  return `${pad2(date.getDate())}/${pad2(date.getMonth() + 1)}`;
}

function formatDayFull(date) {
  return `${formatDayShort(date)}/${date.getFullYear()}`;
}

function getBucketKey(date, rangeKey) {
  if (rangeKey === 'DAY') {
    return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
  }
  if (rangeKey === 'WEEK') {
    const monday = startOfIsoWeek(date);
    return `${monday.getFullYear()}-${pad2(monday.getMonth() + 1)}-${pad2(monday.getDate())}`;
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}`;
}

function buildBuckets(rangeKey, nowDate) {
  const config = OVERVIEW_TIME_RANGES[rangeKey] || OVERVIEW_TIME_RANGES.WEEK;
  const buckets = [];

  if (config.key === 'DAY') {
    const today = startOfDay(nowDate);
    for (let offset = config.bucketCount - 1; offset >= 0; offset -= 1) {
      const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() - offset);
      buckets.push({
        key: getBucketKey(d, 'DAY'),
        label: formatDayShort(d),
        tooltipLabel: formatDayFull(d),
        eventsCount: 0,
        paidAmount: 0,
      });
    }
    return { config, buckets };
  }

  if (config.key === 'WEEK') {
    const currentMonday = startOfIsoWeek(nowDate);
    for (let offset = config.bucketCount - 1; offset >= 0; offset -= 1) {
      const monday = new Date(
        currentMonday.getFullYear(),
        currentMonday.getMonth(),
        currentMonday.getDate() - offset * 7
      );
      const sunday = new Date(
        monday.getFullYear(),
        monday.getMonth(),
        monday.getDate() + 6
      );
      buckets.push({
        key: getBucketKey(monday, 'WEEK'),
        label: formatDayShort(monday),
        tooltipLabel: `${formatDayShort(monday)} – ${formatDayShort(sunday)}`,
        eventsCount: 0,
        paidAmount: 0,
      });
    }
    return { config, buckets };
  }

  const currentMonthStart = new Date(nowDate.getFullYear(), nowDate.getMonth(), 1);
  for (let offset = config.bucketCount - 1; offset >= 0; offset -= 1) {
    const mDate = new Date(
      currentMonthStart.getFullYear(),
      currentMonthStart.getMonth() - offset,
      1
    );
    const monthNum = mDate.getMonth() + 1;
    buckets.push({
      key: getBucketKey(mDate, 'MONTH'),
      label: `T${monthNum}`,
      tooltipLabel: `Tháng ${pad2(monthNum)}/${mDate.getFullYear()}`,
      eventsCount: 0,
      paidAmount: 0,
    });
  }
  return { config, buckets };
}

/**
 * Extract only worker-confirmed payment receipts ({ amount, date }).
 * Prefers confirmed per-tranche transactions to avoid mixing partial payment dates.
 */
export function getConfirmedPaymentEntries(payments = []) {
  const entries = [];

  (payments || []).forEach((payment) => {
    if (!payment) return;

    const txs = Array.isArray(payment.transactions) ? payment.transactions : [];
    const confirmedTxs = txs.filter(
      (tx) =>
        tx &&
        CONFIRMED_TX_STATUSES.has(String(tx.workerConfirmStatus || '').toUpperCase()) &&
        Number(tx.workerReceivedAmount) > 0
    );

    if (confirmedTxs.length > 0) {
      confirmedTxs.forEach((tx) => {
        const date = toValidDate(
          tx.workerConfirmedAt ||
            payment.workerConfirmedAt ||
            tx.declaredAt ||
            payment.declaredAt ||
            payment.createdAt
        );
        if (!date) return;
        entries.push({
          amount: Number(tx.workerReceivedAmount),
          date,
        });
      });
      return;
    }

    if (!CONFIRMED_PAYMENT_STATUSES.has(String(payment.status || '').toUpperCase())) {
      return;
    }

    const received = Number(payment.confirmedReceivedAmount);
    const fallback = Number(payment.declaredAmount) || Number(payment.agreedAmount) || 0;
    const amount = received > 0 ? received : fallback;
    if (!(amount > 0)) return;

    const date = toValidDate(
      payment.workerConfirmedAt || payment.declaredAt || payment.createdAt
    );
    if (!date) return;

    entries.push({ amount, date });
  });

  return entries;
}

/**
 * Build contiguous DAY / WEEK / MONTH buckets for created events and confirmed paid amount.
 */
export function buildOverviewTimelineSeries({
  events = [],
  payments = [],
  range = 'WEEK',
  now = new Date(),
} = {}) {
  const nowDate = toValidDate(now) || new Date();
  const { config, buckets } = buildBuckets(range, nowDate);
  const bucketMap = new Map(buckets.map((bucket) => [bucket.key, bucket]));

  let totalCreatedEvents = 0;
  (events || []).forEach((evt) => {
    if (!evt || evt.status === 'CANCELLED') return;
    const createdDate = toValidDate(evt.createdAt || evt.eventDate || evt.startTime);
    if (!createdDate) return;
    const bucket = bucketMap.get(getBucketKey(createdDate, config.key));
    if (!bucket) return;
    bucket.eventsCount += 1;
    totalCreatedEvents += 1;
  });

  let totalConfirmedPaid = 0;
  getConfirmedPaymentEntries(payments).forEach(({ amount, date }) => {
    const bucket = bucketMap.get(getBucketKey(date, config.key));
    if (!bucket) return;
    bucket.paidAmount += amount;
    totalConfirmedPaid += amount;
  });

  return {
    rangeKey: config.key,
    windowLabel: config.windowLabel,
    buckets,
    totalCreatedEvents,
    totalConfirmedPaid,
  };
}
