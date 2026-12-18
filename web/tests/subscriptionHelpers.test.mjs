import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  formatSubscriptionPlanDisplay,
  getFreeTrialNote,
  isSubscriptionActive,
  isSubscriptionExpired,
} from '../src/pages/eo/utils/subscriptionHelpers.js';

const now = Date.parse('2026-12-17T10:00:00+07:00');
const paid = {
  subscriptionId: 'paid-plan',
  planType: 'MATCHING_PLUS',
  status: 'ACTIVE',
  expiresAt: '2027-01-01T00:00:00+07:00',
  remainingEvents: 2,
};
const trial = {
  ...paid,
  subscriptionId: 'trial-plan',
  planType: 'FREE_TRIAL',
};

test('Expired paid plans retain their IDs without blocking a first trial', () => {
  const expired = { ...paid, status: 'EXPIRED', remainingEvents: 0 };
  assert.equal(isSubscriptionExpired(expired, now), true);
  assert.equal(isSubscriptionActive(expired, now), false);
  assert.equal(getFreeTrialNote(expired, [expired], now), null);
});

test('Expiration flags and dates override a stale ACTIVE status', () => {
  for (const subscription of [
    { ...paid, expired: true },
    { ...paid, isExpired: true },
    { ...paid, expiresAt: '2026-12-17T10:00:00+07:00' },
  ]) {
    assert.equal(isSubscriptionActive(subscription, now), false);
    assert.equal(getFreeTrialNote(subscription, [], now), null);
  }
});

test('An active paid plan still blocks trial activation even after it runs out of quota', () => {
  assert.equal(getFreeTrialNote({ ...paid, remainingEvents: 0 }, [], now),
    'Gói trả phí đang còn hiệu lực');
});

test('Trial eligibility accounts for past trials and distinguishes active trial quota', () => {
  const expiredPaid = { ...paid, status: 'EXPIRED' };
  const expiredTrial = { ...trial, status: 'EXPIRED' };
  assert.equal(getFreeTrialNote(expiredPaid, [expiredTrial], now),
    'Đã kích hoạt gói dùng thử trước đây');
  assert.equal(getFreeTrialNote(trial, [], now), 'Đang sử dụng gói dùng thử');
  assert.equal(getFreeTrialNote({ ...trial, remainingEvents: 0 }, [], now),
    'Đã sử dụng hết lượt trải nghiệm');
  assert.equal(getFreeTrialNote({ ...paid, planType: 'INVITE_ONLY' }, [], now), null);
});

test('formatSubscriptionPlanDisplay strips stacked suffix/parentheses and uses unified label for multi-plan pools', () => {
  assert.equal(
    formatSubscriptionPlanDisplay({ ...paid, planName: 'Mid size (4 gói cộng dồn)' }, [], now),
    'Gói tuyển dụng tổng hợp',
  );
  assert.equal(
    formatSubscriptionPlanDisplay(
      { ...paid, planName: 'Mid size' },
      [paid, { ...trial, subscriptionId: 'paid-2' }],
      now,
    ),
    'Gói tuyển dụng tổng hợp',
  );
  assert.equal(
    formatSubscriptionPlanDisplay({ ...paid, planName: 'Mid size' }, [paid], now),
    'Mid size',
  );
  assert.equal(
    formatSubscriptionPlanDisplay({ ...paid, planName: 'Gói Cơ Bản (Đã hết hạn)' }, [], now),
    'Gói Cơ Bản',
  );
  assert.equal(
    formatSubscriptionPlanDisplay(null, [], now),
    'Chưa có gói dịch vụ',
  );
});
