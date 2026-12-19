import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildOverviewTimelineSeries,
  getConfirmedPaymentEntries,
} from '../src/pages/eo/components/overview/overviewTimelineHelpers.js';

const NOW = new Date(2026, 11, 19, 16, 30, 0); // 19/12/2026 local

test('getConfirmedPaymentEntries includes only worker-confirmed payments and tranches', () => {
  const entries = getConfirmedPaymentEntries([
    {
      status: 'DECLARED_PENDING_WORKER',
      declaredAmount: 500000,
      declaredAt: '2026-12-19T08:00:00',
    },
    {
      status: 'DISPUTED',
      confirmedReceivedAmount: 0,
      declaredAmount: 300000,
      declaredAt: '2026-12-19T08:00:00',
    },
    {
      status: 'CONFIRMED_FULL',
      confirmedReceivedAmount: 260000,
      workerConfirmedAt: '2026-12-18T10:00:00',
    },
    {
      status: 'CONFIRMED_PARTIAL',
      confirmedReceivedAmount: 100000,
      transactions: [
        {
          workerConfirmStatus: 'RECEIVED_PARTIAL',
          workerReceivedAmount: 100000,
          workerConfirmedAt: '2026-12-17T09:00:00',
        },
        {
          workerConfirmStatus: 'NOT_RECEIVED',
          workerReceivedAmount: 50000,
          workerConfirmedAt: '2026-12-18T09:00:00',
        },
      ],
    },
  ]);

  assert.equal(entries.length, 2);
  assert.deepEqual(
    entries.map((item) => item.amount),
    [260000, 100000]
  );
});

test('buildOverviewTimelineSeries groups DAY buckets and excludes cancelled events', () => {
  const series = buildOverviewTimelineSeries({
    range: 'DAY',
    now: NOW,
    events: [
      { status: 'ACTIVE', createdAt: '2026-12-19T08:00:00' },
      { status: 'DRAFT', createdAt: '2026-12-19T12:00:00' },
      { status: 'CANCELLED', createdAt: '2026-12-19T13:00:00' },
      { status: 'COMPLETED', createdAt: '2026-12-13T10:00:00' },
      { status: 'COMPLETED', createdAt: '2026-12-10T10:00:00' }, // outside 7 days
    ],
    payments: [
      {
        status: 'CONFIRMED_FULL',
        confirmedReceivedAmount: 200000,
        workerConfirmedAt: '2026-12-19T14:00:00',
      },
      {
        status: 'DECLARED_PENDING_WORKER',
        declaredAmount: 999000,
        declaredAt: '2026-12-19T15:00:00',
      },
    ],
  });

  assert.equal(series.buckets.length, 7);
  assert.equal(series.buckets[0].label, '13/12');
  assert.equal(series.buckets[6].label, '19/12');
  assert.equal(series.buckets[0].eventsCount, 1);
  assert.equal(series.buckets[6].eventsCount, 2);
  assert.equal(series.buckets[6].paidAmount, 200000);
  assert.equal(series.totalCreatedEvents, 3);
  assert.equal(series.totalConfirmedPaid, 200000);
});

test('buildOverviewTimelineSeries groups WEEK and MONTH buckets correctly', () => {
  const weekSeries = buildOverviewTimelineSeries({
    range: 'WEEK',
    now: NOW,
    events: [
      { status: 'ACTIVE', createdAt: '2026-12-14T08:00:00' }, // Mon of current week
      { status: 'COMPLETED', createdAt: '2026-11-30T08:00:00' }, // 2 weeks prior
    ],
    payments: [],
  });
  assert.equal(weekSeries.buckets.length, 8);
  assert.equal(weekSeries.buckets[7].label, '14/12');
  assert.equal(weekSeries.buckets[7].eventsCount, 1);
  assert.equal(weekSeries.buckets[5].label, '30/11');
  assert.equal(weekSeries.buckets[5].eventsCount, 1);

  const monthSeries = buildOverviewTimelineSeries({
    range: 'MONTH',
    now: NOW,
    events: [
      { status: 'COMPLETED', createdAt: '2026-11-10T08:00:00' },
      { status: 'ACTIVE', createdAt: '2026-12-01T08:00:00' },
    ],
    payments: [
      {
        status: 'CONFIRMED_FULL',
        confirmedReceivedAmount: 700000,
        workerConfirmedAt: '2026-12-17T08:00:00',
      },
    ],
  });
  assert.equal(monthSeries.buckets.length, 6);
  assert.equal(monthSeries.buckets[4].label, 'T11');
  assert.equal(monthSeries.buckets[4].eventsCount, 1);
  assert.equal(monthSeries.buckets[5].label, 'T12');
  assert.equal(monthSeries.buckets[5].eventsCount, 1);
  assert.equal(monthSeries.buckets[5].paidAmount, 700000);
});
