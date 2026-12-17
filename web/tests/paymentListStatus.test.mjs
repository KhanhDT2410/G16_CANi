import assert from 'node:assert/strict';
import { test } from 'node:test';
import { getPaymentListStatus } from '../src/pages/eo/utils/paymentListStatus.js';

test('An open dispute takes precedence over the underlying payment status', () => {
  assert.equal(getPaymentListStatus({ status: 'CONFIRMED_FULL', disputeStatus: 'OPEN' }), 'DISPUTED');
  assert.equal(getPaymentListStatus({ status: 'DISPUTED' }), 'DISPUTED');
});

test('A closed dispute stays resolved even if the payment still carries an earlier status', () => {
  for (const disputeStatus of ['RESOLVED', 'FINAL_RESOLVED', 'UNVERIFIED']) {
    assert.equal(getPaymentListStatus({ status: 'DISPUTED', disputeStatus }), 'RESOLVED');
    assert.equal(getPaymentListStatus({ status: 'CONFIRMED_FULL', disputeStatus }), 'RESOLVED');
  }
});

test('Payments without a dispute use their own status and undeclared fallback', () => {
  assert.equal(getPaymentListStatus({ status: 'CONFIRMED_FULL' }), 'CONFIRMED_FULL');
  assert.equal(getPaymentListStatus({ status: 'UNVERIFIED' }), 'UNVERIFIED');
  assert.equal(getPaymentListStatus({}), 'NOT_DECLARED');
});
