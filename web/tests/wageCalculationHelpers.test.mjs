import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  computeActualHoursBreakdown,
  computeShiftCost,
  computeShiftEndSummary,
  formatShiftDuration,
  getShiftBillableHours,
  getShiftDurationMinutes,
  isShiftReadyForEndSummary,
} from '../src/pages/eo/utils/wageCalculationHelpers.js';

describe('Thời lượng và dự toán khi thiết lập ca', () => {
  const startTime = '2026-12-17T09:00:00+07:00';
  const hourlyWage = 60000;

  it('Hiển thị riêng ca 10 và 12 phút, cùng áp dụng mức tính thù lao tối thiểu 30 phút', () => {
    for (const minute of [10, 12]) {
      const endTime = `2026-12-17T09:${minute}:00+07:00`;
      const minutes = getShiftDurationMinutes(startTime, endTime);
      assert.equal(minutes, minute);
      assert.equal(formatShiftDuration(minutes), `${minute} phút`);
      assert.equal(getShiftBillableHours(startTime, endTime), 0.5);
      assert.equal(computeShiftCost({ startTime, endTime, hourlyWage, requiredWorkers: 2, allowance: 5000 }), 65000);
    }
  });

  it('Tính đúng theo phút khi ca dài hơn 30 phút và chỉ làm tròn số tiền', () => {
    const endTime = '2026-12-17T10:10:00+07:00';
    assert.equal(formatShiftDuration(getShiftDurationMinutes(startTime, endTime)), '1 giờ 10 phút');
    assert.equal(getShiftBillableHours(startTime, endTime), 70 / 60);
    assert.equal(computeShiftCost({ startTime, endTime, hourlyWage: 50000 }), 58333);
  });
});

describe('wageCalculationHelpers (UC-85 & Tổng kết ca)', () => {
  const baseShift = {
    shiftId: 'shift-1',
    jobType: 'Lễ tân',
    status: 'IN_PROGRESS',
    startTime: '2026-11-29T08:00:00Z',
    endTime: '2026-11-29T12:00:00Z', // 4 giờ
    hourlyWage: 50000,
    allowance: 0,
    emergencyBonus: 0,
    confirmedWorkers: 3,
  };

  it('Ca làm đủ giờ -> tính đúng giờ thực tế, giờ kế hoạch và tiền công', () => {
    const assignment = {
      assignmentId: 'a-1',
      assignmentStatus: 'COMPLETED',
      checkinTime: '2026-11-29T08:00:00Z',
      checkoutTime: '2026-11-29T12:00:00Z',
      hoursWorked: 4,
    };

    const res = computeActualHoursBreakdown({ assignment, shift: baseShift });
    assert.equal(res.plannedHours, 4);
    assert.equal(res.actualHours, 4);
    assert.equal(res.isEstimatedFromCheckin, false);
    assert.equal(res.hourlyWage, 50000);
    assert.equal(res.plannedPay, 200000);
    assert.equal(res.actualPay, 200000);
  });

  it('Về sớm dưới 0.5h -> áp dụng sàn tối thiểu 0.5 giờ khi đã vào ca', () => {
    const earlyViaTimestamps = computeActualHoursBreakdown({
      assignment: {
        assignmentId: 'a-2',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T08:15:00Z', // 0.25h
      },
      shift: baseShift,
    });
    assert.equal(earlyViaTimestamps.actualHours, 0.5);
    assert.equal(earlyViaTimestamps.isEstimatedFromCheckin, false);
    assert.equal(earlyViaTimestamps.actualPay, 25000);
    assert.equal(earlyViaTimestamps.plannedPay, 200000);

    const earlyViaHoursWorked = computeActualHoursBreakdown({
      assignment: {
        assignmentId: 'a-3',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T08:10:00Z',
        hoursWorked: 0.17,
      },
      shift: baseShift,
    });
    assert.equal(earlyViaHoursWorked.actualHours, 0.5);
    assert.equal(earlyViaHoursWorked.actualPay, 25000);
  });

  it('Đã vào ca nhưng chưa kết ca -> tạm tính đến hiện tại và áp dụng sàn 0.5h', () => {
    const checkin = '2026-11-29T08:00:00Z';
    const now10m = new Date('2026-11-29T08:10:00Z');
    const resShort = computeActualHoursBreakdown({
      assignment: { assignmentId: 'a-4', assignmentStatus: 'CHECKED_IN', checkinTime: checkin },
      shift: baseShift,
      now: now10m,
    });
    assert.equal(resShort.actualHours, 0.5);
    assert.equal(resShort.isEstimatedFromCheckin, true);
    assert.equal(resShort.actualPay, 25000);

    const now2h30 = new Date('2026-11-29T10:30:00Z');
    const resMid = computeActualHoursBreakdown({
      assignment: { assignmentId: 'a-4', assignmentStatus: 'CHECKED_IN', checkinTime: checkin },
      shift: baseShift,
      now: now2h30,
    });
    assert.equal(resMid.actualHours, 2.5);
    assert.equal(resMid.isEstimatedFromCheckin, true);
    assert.equal(resMid.actualPay, 125000);

    // Nếu now vượt quá endTime mà chưa kết ca -> chặn tối đa ở endTime
    const nowLate = new Date('2026-11-29T15:00:00Z');
    const resCapped = computeActualHoursBreakdown({
      assignment: { assignmentId: 'a-4', assignmentStatus: 'CHECKED_IN', checkinTime: checkin },
      shift: baseShift,
      now: nowLate,
    });
    assert.equal(resCapped.actualHours, 4);
    assert.equal(resCapped.isEstimatedFromCheckin, true);
    assert.equal(resCapped.actualPay, 200000);
  });

  it('Có phụ cấp + thưởng khẩn cấp và làm tròn giờ/tiền chuẩn VNĐ', () => {
    const shiftWithBonus = {
      ...baseShift,
      hourlyWage: 55000,
      allowance: 30000,
      emergencyBonus: 25000,
    };
    // 2 giờ 20 phút = 2.3333... -> làm tròn 2.33h -> 55000 * 2.33 + 30000 + 40000 (assignment override) = 198150
    const res = computeActualHoursBreakdown({
      assignment: {
        assignmentId: 'a-5',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T10:20:00Z',
        emergencyBonus: 40000,
      },
      shift: shiftWithBonus,
    });
    assert.equal(res.plannedHours, 4);
    assert.equal(res.actualHours, 2.33);
    assert.equal(res.allowance, 30000);
    assert.equal(res.emergencyBonus, 40000);
    assert.equal(res.plannedPay, 290000); // 55000*4 + 30000 + 40000
    assert.equal(res.actualPay, 198150); // Math.round(55000*2.33 + 30000 + 40000)
  });

  it('Nhân sự Vắng mặt không báo trước (NO_SHOW) -> 0 giờ thực tế và 0 đồng thực tính', () => {
    const res = computeActualHoursBreakdown({
      assignment: {
        assignmentId: 'a-noshow',
        assignmentStatus: 'NO_SHOW',
      },
      shift: { ...baseShift, allowance: 20000 },
    });
    assert.equal(res.actualHours, 0);
    assert.equal(res.actualPay, 0);
    assert.equal(res.plannedPay, 220000);
  });

  it('computeShiftEndSummary & isShiftReadyForEndSummary tổng hợp đúng KPI và điều kiện banner', () => {
    const attendanceList = [
      {
        assignmentId: 'w-1',
        workerName: 'Nguyễn Văn A',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T12:00:00Z',
        hoursWorked: 4,
        eoConfirmed: true,
        paymentStatus: 'CONFIRMED_FULL',
        declaredAmount: 200000,
        hasReviewedWorker: true,
      },
      {
        assignmentId: 'w-2',
        workerName: 'Trần Thị B',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T10:00:00Z',
        hoursWorked: 2,
        eoConfirmed: true,
        paymentStatus: 'NOT_DECLARED',
        hasReviewedWorker: false,
      },
      {
        assignmentId: 'w-3',
        workerName: 'Lê Văn C',
        assignmentStatus: 'NO_SHOW',
        eoConfirmed: false,
      },
    ];

    const summary = computeShiftEndSummary({ shift: baseShift, attendanceList });
    assert.equal(summary.totalConfirmed, 3);
    assert.equal(summary.eligibleCount, 2);
    assert.equal(summary.completedCount, 2);
    assert.equal(summary.noShowCount, 1);
    assert.equal(summary.totalActualHours, 6);
    assert.equal(summary.totalPlannedHours, 8);
    assert.equal(summary.totalActualPay, 300000);
    assert.equal(summary.totalPlannedPay, 400000);
    assert.equal(summary.paidCount, 1);
    assert.equal(summary.reviewedCount, 1);
    assert.equal(summary.totalDeclaredPay, 200000);
    assert.equal(summary.unpaidEligibleAssignments.length, 1);
    assert.equal(summary.unpaidEligibleAssignments[0].assignmentId, 'w-2');

    const bannerReady = isShiftReadyForEndSummary({
      shift: baseShift,
      dynamicStatusCode: 'IN_PROGRESS',
      attendanceList,
    });
    assert.equal(bannerReady.allCheckedInCompleted, true);
    assert.equal(bannerReady.showEndBanner, true);

    const bannerNotReady = isShiftReadyForEndSummary({
      shift: baseShift,
      dynamicStatusCode: 'IN_PROGRESS',
      attendanceList: [
        ...attendanceList,
        {
          assignmentId: 'w-4',
          assignmentStatus: 'CHECKED_IN',
          checkinTime: '2026-11-29T08:05:00Z',
        },
      ],
    });
    assert.equal(bannerNotReady.allCheckedInCompleted, false);
    assert.equal(bannerNotReady.showEndBanner, false);
  });

  it('Nhân sự chỉ mới nhận ca (CONFIRMED chưa vào ca) và CANCELLED không tăng eligibleCount hay unpaidEligibleAssignments', () => {
    const attendanceList = [
      {
        assignmentId: 'w-attended',
        workerName: 'Nguyễn Văn A',
        assignmentStatus: 'COMPLETED',
        checkinTime: '2026-11-29T08:00:00Z',
        checkoutTime: '2026-11-29T12:00:00Z',
        hoursWorked: 4,
        eoConfirmed: true,
        paymentStatus: 'NOT_DECLARED',
        hasReviewedWorker: false,
      },
      {
        assignmentId: 'w-confirmed-only',
        workerName: 'Chưa vào ca',
        assignmentStatus: 'CONFIRMED',
        checkinTime: null,
        eoConfirmed: false,
        paymentStatus: 'NOT_DECLARED',
        hasReviewedWorker: false,
      },
      {
        assignmentId: 'w-cancelled',
        workerName: 'Đã hủy',
        assignmentStatus: 'CANCELLED',
        checkinTime: null,
        eoConfirmed: false,
        paymentStatus: null,
        hasReviewedWorker: false,
      },
    ];

    const summary = computeShiftEndSummary({ shift: baseShift, attendanceList });
    assert.equal(summary.eligibleCount, 1);
    assert.equal(summary.notCheckedInCount, 1);
    assert.equal(summary.noShowCount, 1);
    assert.equal(summary.unpaidEligibleAssignments.length, 1);
    assert.equal(summary.unpaidEligibleAssignments[0].assignmentId, 'w-attended');

    const confirmedRow = summary.rows.find((r) => r.assignment.assignmentId === 'w-confirmed-only');
    assert.equal(confirmedRow.notCheckedIn, true);
    assert.equal(confirmedRow.hasAttended, false);
    assert.equal(confirmedRow.needsAction, false);
  });
});
