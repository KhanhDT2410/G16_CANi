/**
 * Pure helpers for ShiftWorkspacePage (40+ worker scale, checklist parsing, status & sorting).
 */

export function parseShiftChecklistTasks(checklist) {
  if (!checklist) return [];
  try {
    const parsed = typeof checklist === 'string' ? JSON.parse(checklist) : checklist;
    if (Array.isArray(parsed)) {
      return parsed.map((t, idx) => {
        if (typeof t === 'string') {
          return {
            id: `task_${idx}`,
            label: t,
            isRequiredEvidence: false,
            instruction: null,
          };
        }
        const id = String(t.id ?? t.taskId ?? `chk_${idx + 1}`);
        const label = String(t.title ?? t.label ?? t.name ?? `Nhiệm vụ ${idx + 1}`);
        const isRequiredEvidence = Boolean(t.isRequiredEvidence ?? t.requiresEvidence ?? false);
        const instruction = t.instruction || null;
        return { id, label, isRequiredEvidence, instruction };
      });
    }
  } catch {
    // ignore invalid json
  }
  return [];
}

export function parseWorkerChecklistProgressMap(rawProgress) {
  if (!rawProgress) return {};
  try {
    const parsed = typeof rawProgress === 'string' ? JSON.parse(rawProgress) : rawProgress;
    if (typeof parsed === 'object' && parsed !== null && !Array.isArray(parsed)) {
      return parsed;
    }
    if (Array.isArray(parsed)) {
      const map = {};
      parsed.forEach((item, idx) => {
        if (typeof item === 'string') {
          map[item] = { isCompleted: true };
        } else if (item && typeof item === 'object') {
          const key = String(item.id ?? item.taskId ?? item.title ?? `chk_${idx + 1}`);
          map[key] = {
            isCompleted: Boolean(item.isCompleted ?? item.completed ?? item.done ?? item.checked ?? false),
            evidenceImageUrl: item.evidenceImageUrl || item.proofUrl || null,
            evidenceSubmittedAt: item.evidenceSubmittedAt || null,
            completedAt: item.completedAt || null,
          };
        }
      });
      return map;
    }
  } catch {
    // ignore
  }
  return {};
}

export function hasWorkerAttended(item) {
  if (!item) return false;
  const status = String(item.assignmentStatus || '').toUpperCase();
  if (status === 'NO_SHOW' || status === 'CANCELLED') return false;
  return Boolean(item.checkinTime);
}

export function canEoDeclarePayment(item, shiftStatus = null) {
  const resolvedShiftStatus = String(shiftStatus || item?.shiftStatus || '').toUpperCase();
  if (resolvedShiftStatus === 'CANCELLED') return false;
  return (
    hasWorkerAttended(item) &&
    Boolean(item.eoConfirmed) &&
    (!item.paymentStatus || item.paymentStatus === 'NOT_DECLARED')
  );
}

export function canEoConfirmWorker(workerItem, shiftChecklistTasks = []) {
  if (!workerItem) return false;
  if (workerItem.assignmentStatus === 'NO_SHOW' || workerItem.assignmentStatus === 'CANCELLED') {
    return false;
  }
  if (!workerItem.checkinTime) return false;
  if (workerItem.eoConfirmed) return false;

  if (!shiftChecklistTasks || shiftChecklistTasks.length === 0) {
    return true;
  }

  const progressMap = parseWorkerChecklistProgressMap(workerItem.checklistRawProgress);
  for (const task of shiftChecklistTasks) {
    const prog = progressMap[task.id] || progressMap[task.label];
    const isDone = Boolean(prog?.isCompleted || workerItem.isChecklistCompleted);
    if (!isDone) return false;
    if (task.isRequiredEvidence) {
      const hasProof = Boolean(prog?.evidenceImageUrl && String(prog.evidenceImageUrl).trim().length > 0);
      if (!hasProof) return false;
    }
  }
  return true;
}

export function getWorkerChecklistSummary(workerItem, shiftChecklistTasks = []) {
  const progressMap = parseWorkerChecklistProgressMap(workerItem.checklistRawProgress);
  const total = shiftChecklistTasks.length;
  let done = 0;
  let missingEvidence = 0;
  const evidenceItems = [];

  shiftChecklistTasks.forEach((t) => {
    const prog = progressMap[t.id] || progressMap[t.label] || {};
    const isDone = Boolean(prog.isCompleted || workerItem.isChecklistCompleted);
    const hasUrl = Boolean(prog.evidenceImageUrl && String(prog.evidenceImageUrl).trim().length > 0);
    if (isDone) done += 1;
    if (t.isRequiredEvidence && !hasUrl) missingEvidence += 1;
    if (hasUrl) {
      evidenceItems.push({
        id: t.id,
        label: t.label,
        url: prog.evidenceImageUrl,
        submittedAt: prog.evidenceSubmittedAt || prog.completedAt || null,
      });
    }
  });

  return { total, done, missingEvidence, evidenceItems };
}

export function getWorkerAttentionFlags(workerItem) {
  const isNoShow = workerItem.assignmentStatus === 'NO_SHOW';
  const isCancelled = workerItem.assignmentStatus === 'CANCELLED';
  const isCheckedIn = !isNoShow && !isCancelled && Boolean(workerItem.checkinTime);
  const isCompleted =
    !isNoShow &&
    !isCancelled &&
    Boolean(workerItem.checkinTime) &&
    (workerItem.assignmentStatus === 'COMPLETED' || workerItem.checkoutTime != null);
  const isWaiting = !isNoShow && !isCancelled && !isCheckedIn && !isCompleted;
  const isLate = Boolean(isCheckedIn && workerItem.isOnTime === false);
  const hasPaymentIssue =
    workerItem.paymentStatus === 'DISPUTED' ||
    workerItem.workerConfirmStatus === 'NOT_RECEIVED' ||
    workerItem.workerConfirmStatus === 'RECEIVED_PARTIAL';

  return {
    isNoShow,
    isCancelled,
    isCheckedIn,
    isCompleted,
    isWaiting,
    isLate,
    hasPaymentIssue,
    needsAttention: !isCancelled && (isWaiting || (isLate && !workerItem.eoConfirmed) || hasPaymentIssue),
  };
}

export function getWorkerStageStatus(workerItem, shiftChecklistTasks = []) {
  if (!workerItem) {
    return { pill: 'gray', text: 'Không rõ', subtext: '' };
  }
  const flags = getWorkerAttentionFlags(workerItem);
  if (flags.isCancelled) {
    return { pill: 'gray', text: 'Đã hủy', subtext: 'Không tham gia ca' };
  }
  if (flags.isNoShow) {
    return { pill: 'red', text: 'Vắng mặt', subtext: 'Không điểm danh' };
  }
  if (workerItem.hasOpenDispute) {
    return { pill: 'red', text: 'Đang khiếu nại', subtext: 'Chờ CSKH xử lý' };
  }
  if (!hasWorkerAttended(workerItem)) {
    return { pill: 'gray', text: 'Chưa vào ca', subtext: 'Chờ quét QR vào ca' };
  }

  const canVerify = canEoConfirmWorker(workerItem, shiftChecklistTasks);

  if (!flags.isCompleted) {
    if (workerItem.eoConfirmed) {
      return { pill: 'green', text: 'Đã duyệt công', subtext: 'Chờ kết ca' };
    }
    if (canVerify) {
      return { pill: 'blue', text: 'Chờ duyệt công', subtext: 'Đủ đầu việc & ảnh' };
    }
    return {
      pill: 'yellow',
      text: 'Đang trong ca',
      subtext: shiftChecklistTasks.length > 0 ? 'Đang làm đầu việc' : 'Đang thực hiện ca',
    };
  }

  if (!workerItem.eoConfirmed) {
    return canVerify
      ? { pill: 'blue', text: 'Đã kết ca · Chờ duyệt', subtext: 'Đủ điều kiện duyệt' }
      : { pill: 'yellow', text: 'Đã kết ca · Thiếu minh chứng', subtext: 'Cần kiểm tra lại' };
  }

  if (workerItem.workerConfirmStatus === 'RECEIVED_FULL' || workerItem.paymentStatus === 'CONFIRMED_FULL') {
    return { pill: 'green', text: 'Hoàn tất ca', subtext: 'Đã duyệt & trả đủ' };
  }
  if (flags.hasPaymentIssue) {
    return { pill: 'red', text: 'Lệch thanh toán', subtext: 'Cần đối soát lại' };
  }
  if (workerItem.paymentStatus === 'DECLARED_PENDING_WORKER') {
    return { pill: 'blue', text: 'Chờ nhân sự xác nhận', subtext: 'Đã khai báo lương' };
  }
  return { pill: 'yellow', text: 'Chờ thanh toán', subtext: 'Đã duyệt công' };
}

export function getWorkerPriorityRank(workerItem, shiftChecklistTasks = []) {
  const flags = getWorkerAttentionFlags(workerItem);
  if (flags.hasPaymentIssue) return 1;
  if (flags.isWaiting) return 2;
  if (flags.isLate && !workerItem.eoConfirmed) return 3;
  if (hasWorkerAttended(workerItem) && !workerItem.eoConfirmed) {
    return canEoConfirmWorker(workerItem, shiftChecklistTasks) ? 4 : 5;
  }
  if (hasWorkerAttended(workerItem) && workerItem.eoConfirmed && workerItem.paymentStatus !== 'CONFIRMED_FULL') {
    return workerItem.paymentStatus === 'NOT_DECLARED' || !workerItem.paymentStatus ? 6 : 7;
  }
  if (flags.isNoShow || flags.isCancelled) return 8;
  return 9;
}

export function formatTimeShort(timeStr, fallback = '--:--') {
  if (!timeStr) return fallback;
  try {
    return new Date(timeStr).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
  } catch {
    return fallback;
  }
}

export function getSourceLabel(source) {
  switch (source) {
    case 'GROUP':
      return 'Nhóm';
    case 'MATCHING':
      return 'Hệ thống';
    case 'DIRECT':
      return 'Trực tiếp';
    case 'BULK':
      return 'Hàng loạt';
    default:
      return source || '';
  }
}

export function maskPhoneNumber(phone) {
  if (!phone) return 'Chưa có SĐT';
  const trimmed = String(phone).trim();
  if (!trimmed) return 'Chưa có SĐT';
  if (trimmed.length <= 5) return '***';
  return `${trimmed.slice(0, 3)}***${trimmed.slice(-3)}`;
}

export function resolveAutoVerifyPayload(assignment, shift) {
  const skillId =
    assignment?.confirmedPerformedSkillId ||
    assignment?.performedSkillId ||
    shift?.performedSkillId ||
    (Array.isArray(shift?.requiredSkills) && shift.requiredSkills.length === 1
      ? shift.requiredSkills[0]
      : null);

  return skillId
    ? { confirmedPerformedSkillId: skillId, confirmPerformedSkill: true }
    : { confirmPerformedSkill: true };
}
