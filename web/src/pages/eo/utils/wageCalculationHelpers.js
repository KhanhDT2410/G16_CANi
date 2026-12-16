import { roundVndAmount } from './eventHelpers.js';

export const MIN_BILLABLE_HOURS = 0.5;

export function roundHours(hours) {
  const num = Number(hours);
  if (!Number.isFinite(num) || num <= 0) return 0;
  return Math.round(num * 100) / 100;
}

export function formatHoursVi(hours) {
  const rounded = roundHours(hours);
  return String(rounded);
}

function parseValidDate(value) {
  if (!value) return null;
  const date = value instanceof Date ? value : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function getShiftDurationMinutes(start, end) {
  const startDate = parseValidDate(start);
  const endDate = parseValidDate(end);
  if (!startDate || !endDate || endDate <= startDate) return null;
  return Math.floor((endDate - startDate) / 60000);
}

export function formatShiftDuration(minutes) {
  if (minutes === null) return 'Chưa xác định';
  const hours = Math.floor(minutes / 60);
  const remainingMinutes = minutes % 60;
  if (!hours) return `${remainingMinutes} phút`;
  return remainingMinutes ? `${hours} giờ ${remainingMinutes} phút` : `${hours} giờ`;
}

export function getShiftBillableHours(start, end, fallbackHours = 4) {
  const minutes = getShiftDurationMinutes(start, end);
  return minutes === null ? fallbackHours : Math.max(MIN_BILLABLE_HOURS, minutes / 60);
}

export function computeShiftCost(shift, fallbackHours) {
  if (Number(shift?.totalCost) > 0) return Number(shift.totalCost);
  const hours = getShiftBillableHours(shift?.startTime, shift?.endTime, fallbackHours);
  const workers = Math.max(1, Number(shift?.requiredWorkers) || 1);
  const hourlyWage = Math.max(0, Number(shift?.hourlyWage) || 0);
  const allowance = Math.max(0, Number(shift?.allowance) || 0);
  return roundVndAmount(hours * workers * hourlyWage + allowance);
}

function resolveNowDate(now) {
  return parseValidDate(now) || new Date();
}

/**
 * Tính bảng phân tách thù lao theo giờ thực tế cho 1 nhân sự trong ca (UC-85).
 * Khớp công thức backend EoEventService (tối thiểu 0.5h khi đã vào ca, làm tròn giờ 2 chữ số, làm tròn VNĐ nguyên).
 */
export function computeActualHoursBreakdown({ assignment = {}, shift = null, now = new Date() } = {}) {
  const item = assignment || {};
  const nowDate = resolveNowDate(now);

  const hourlyWage = Math.max(0, Number(shift?.hourlyWage ?? item.hourlyWage ?? 0) || 0);
  const allowance = Math.max(0, Number(shift?.allowance ?? item.allowance ?? 0) || 0);
  const emergencyBonus = Math.max(0, Number(item.emergencyBonus ?? shift?.emergencyBonus ?? 0) || 0);

  const shiftStart = parseValidDate(shift?.startTime || item.shiftStartTime);
  const shiftEnd = parseValidDate(shift?.endTime || item.shiftEndTime);

  const plannedHours =
    shiftStart && shiftEnd && shiftEnd.getTime() > shiftStart.getTime()
      ? roundHours(Math.max(MIN_BILLABLE_HOURS, (shiftEnd.getTime() - shiftStart.getTime()) / 3600000))
      : 0;

  const fallbackAgreedPay = roundVndAmount(item.agreedWage ?? item.agreedAmount ?? shift?.salary ?? 0);
  const plannedPay =
    hourlyWage > 0 && plannedHours > 0
      ? roundVndAmount(hourlyWage * plannedHours + allowance + emergencyBonus)
      : fallbackAgreedPay;

  const status = String(item.assignmentStatus || '').toUpperCase();
  const isNoShow = status === 'NO_SHOW' || status === 'CANCELLED';

  const checkin = parseValidDate(item.checkinTime);
  const checkout = parseValidDate(item.checkoutTime);
  const rawHoursWorked = item.hoursWorked != null ? Number(item.hoursWorked) : null;
  const hasRecordedHours = Number.isFinite(rawHoursWorked) && rawHoursWorked > 0;

  let actualHours = 0;
  let isEstimatedFromCheckin = false;

  if (!isNoShow) {
    if (hasRecordedHours) {
      actualHours = roundHours(Math.max(MIN_BILLABLE_HOURS, rawHoursWorked));
    } else if (checkin && checkout) {
      const diffHours = Math.max(0, checkout.getTime() - checkin.getTime()) / 3600000;
      actualHours = roundHours(Math.max(MIN_BILLABLE_HOURS, diffHours));
    } else if (checkin) {
      const effectiveEndMs =
        shiftEnd && shiftEnd.getTime() < nowDate.getTime()
          ? shiftEnd.getTime()
          : nowDate.getTime();
      const diffHours = Math.max(0, effectiveEndMs - checkin.getTime()) / 3600000;
      actualHours = roundHours(Math.max(MIN_BILLABLE_HOURS, diffHours));
      isEstimatedFromCheckin = true;
    }
  }

  let actualPay = 0;
  if (!isNoShow && actualHours > 0) {
    actualPay =
      hourlyWage > 0
        ? roundVndAmount(hourlyWage * actualHours + allowance + emergencyBonus)
        : plannedPay;
  }

  return {
    plannedHours,
    actualHours,
    isEstimatedFromCheckin,
    hourlyWage,
    allowance,
    emergencyBonus,
    plannedPay,
    actualPay,
  };
}

/**
 * Tổng hợp số liệu kết thúc ca cho ShiftEndSummaryModal.
 */
export function computeShiftEndSummary({ shift = null, attendanceList = [], now = new Date() } = {}) {
  const list = Array.isArray(attendanceList) ? attendanceList : [];

  let completedCount = 0;
  let noShowCount = 0;
  let notCheckedInCount = 0;
  let eligibleCount = 0;
  let checkedInActiveCount = 0;
  let paidCount = 0;
  let confirmedPaidCount = 0;
  let reviewedCount = 0;
  let totalActualHours = 0;
  let totalPlannedHours = 0;
  let totalActualPay = 0;
  let totalPlannedPay = 0;
  let totalDeclaredPay = 0;

  const unpaidEligibleAssignments = [];

  const rows = list.map((item) => {
    const status = String(item.assignmentStatus || '').toUpperCase();
    const isNoShow = status === 'NO_SHOW';
    const isCancelled = status === 'CANCELLED';
    const noShowOrCancelled = isNoShow || isCancelled;
    const hasAttended = !noShowOrCancelled && Boolean(item.checkinTime);
    const notCheckedIn = !noShowOrCancelled && !item.checkinTime;
    const isCompleted = hasAttended && (status === 'COMPLETED' || item.checkoutTime != null);
    const isCheckedIn = hasAttended;
    const breakdown = computeActualHoursBreakdown({ assignment: item, shift, now });

    const isConfirmedPaid =
      item.paymentStatus === 'CONFIRMED_FULL' || item.workerConfirmStatus === 'RECEIVED_FULL';
    const hasDeclaredPayment =
      isConfirmedPaid ||
      Boolean(item.paymentStatus && item.paymentStatus !== 'NOT_DECLARED' && item.paymentStatus !== 'UNVERIFIED') ||
      Number(item.declaredAmount) > 0;
    const declaredPay = item.declaredAmount != null ? roundVndAmount(item.declaredAmount) : null;
    const isReviewed = Boolean(item.hasReviewedWorker);
    const isUnpaid =
      hasAttended &&
      Boolean(item.eoConfirmed) &&
      (!item.paymentStatus || item.paymentStatus === 'NOT_DECLARED');

    if (noShowOrCancelled) {
      noShowCount += 1;
    } else if (notCheckedIn) {
      notCheckedInCount += 1;
    } else {
      eligibleCount += 1;
      if (isCompleted) completedCount += 1;
      else if (isCheckedIn) checkedInActiveCount += 1;

      totalActualHours += breakdown.actualHours;
      totalPlannedHours += breakdown.plannedHours;
      totalActualPay += breakdown.actualPay;
      totalPlannedPay += breakdown.plannedPay;
    }

    if (hasDeclaredPayment) {
      paidCount += 1;
      totalDeclaredPay += declaredPay ?? breakdown.actualPay ?? 0;
    }
    if (isConfirmedPaid) confirmedPaidCount += 1;
    if (hasAttended && isReviewed) reviewedCount += 1;

    if (isUnpaid) {
      unpaidEligibleAssignments.push(item);
    }

    return {
      assignment: item,
      breakdown,
      isNoShow: noShowOrCancelled,
      isCancelled,
      noShowOrCancelled,
      notCheckedIn,
      hasAttended,
      isCheckedIn,
      isCompleted,
      hasDeclaredPayment,
      isConfirmedPaid,
      declaredPay,
      isReviewed,
      isUnpaid,
      needsAction: hasAttended && (!hasDeclaredPayment || !isReviewed),
    };
  });

  const totalConfirmed = Math.max(Number(shift?.confirmedWorkers || 0), list.length);

  return {
    rows,
    totalConfirmed,
    eligibleCount,
    completedCount,
    checkedInActiveCount,
    noShowCount,
    notCheckedInCount,
    totalActualHours: roundHours(totalActualHours),
    totalPlannedHours: roundHours(totalPlannedHours),
    totalActualPay: roundVndAmount(totalActualPay),
    totalPlannedPay: roundVndAmount(totalPlannedPay),
    totalDeclaredPay: roundVndAmount(totalDeclaredPay),
    paidCount,
    confirmedPaidCount,
    reviewedCount,
    unpaidEligibleAssignments,
  };
}

/**
 * Xác định điều kiện hiển thị banner gợi ý mở màn tổng kết kết thúc ca trên ShiftWorkspacePage.
 */
export function isShiftReadyForEndSummary({ shift = null, dynamicStatusCode = '', attendanceList = [] } = {}) {
  const list = Array.isArray(attendanceList) ? attendanceList : [];
  if (list.length === 0) {
    return { isShiftCompleted: false, allCheckedInCompleted: false, showEndBanner: false };
  }

  const rawStatus = String(shift?.status || '').toUpperCase();
  const isShiftCompleted = rawStatus === 'COMPLETED' || dynamicStatusCode === 'COMPLETED';

  const checkedInWorkers = list.filter((w) => {
    const st = String(w.assignmentStatus || '').toUpperCase();
    return st !== 'NO_SHOW' && st !== 'CANCELLED' && Boolean(w.checkinTime);
  });

  const allCheckedInCompleted =
    checkedInWorkers.length > 0 &&
    checkedInWorkers.every((w) => String(w.assignmentStatus || '').toUpperCase() === 'COMPLETED' || w.checkoutTime != null);

  return {
    isShiftCompleted,
    allCheckedInCompleted,
    showEndBanner: isShiftCompleted || allCheckedInCompleted,
  };
}
