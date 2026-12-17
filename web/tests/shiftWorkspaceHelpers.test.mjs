import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  getWorkerChecklistSummary,
  getWorkerStageStatus,
} from '../src/pages/eo/components/shift-workspace/shiftWorkspaceHelpers.js';

test('getWorkerChecklistSummary excludes legacy shared shift proof image', () => {
  const tasks = [
    { id: 't1', label: 'Đồng phục', isRequiredEvidence: true },
    { id: 't2', label: 'Vào ca', isRequiredEvidence: true },
  ];
  const worker = {
    proofImageUrl: 'priv:evidence/proofs/u1/shared_proof.jpg',
    checklistRawProgress: JSON.stringify({
      t1: { isCompleted: true, evidenceImageUrl: 'priv:evidence/proofs/u1/t1.jpg' },
      t2: { isCompleted: true, evidenceImageUrl: 'priv:evidence/proofs/u1/t2.jpg' },
    }),
  };

  const summary = getWorkerChecklistSummary(worker, tasks);
  assert.equal(summary.evidenceItems.length, 2);
  assert.deepEqual(
    summary.evidenceItems.map((i) => i.id),
    ['t1', 't2']
  );
});

test('getWorkerStageStatus reports exact lifecycle stage across states', () => {
  const tasks = [{ id: 't1', label: 'Đồng phục', isRequiredEvidence: true }];

  assert.equal(getWorkerStageStatus({ assignmentStatus: 'CONFIRMED' }, tasks).text, 'Chưa vào ca');
  assert.equal(
    getWorkerStageStatus({ assignmentStatus: 'CHECKED_IN', checkinTime: '2026-12-18T01:30:00Z' }, tasks).text,
    'Đang trong ca'
  );
  assert.equal(
    getWorkerStageStatus(
      {
        assignmentStatus: 'CHECKED_IN',
        checkinTime: '2026-12-18T01:30:00Z',
        checklistRawProgress: JSON.stringify({ t1: { isCompleted: true, evidenceImageUrl: 'priv:evidence/proofs/u1/t1.jpg' } }),
      },
      tasks
    ).text,
    'Chờ duyệt công'
  );
  assert.equal(
    getWorkerStageStatus(
      {
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-12-18T01:30:00Z',
        checkoutTime: '2026-12-18T05:30:00Z',
        eoConfirmed: true,
        paymentStatus: 'CONFIRMED_FULL',
        workerConfirmStatus: 'RECEIVED_FULL',
      },
      tasks
    ).text,
    'Hoàn tất ca'
  );
  assert.equal(getWorkerStageStatus({ hasOpenDispute: true }, tasks).text, 'Đang khiếu nại');
});
