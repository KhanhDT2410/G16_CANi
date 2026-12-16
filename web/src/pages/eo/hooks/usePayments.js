import { useState, useCallback, useEffect, useRef } from 'react';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import { roundVndAmount } from '../utils/eventHelpers';
import { computeActualHoursBreakdown } from '../utils/wageCalculationHelpers';
import { canEoDeclarePayment } from '../components/shift-workspace/shiftWorkspaceHelpers';

export function usePayments() {
  const [showPaymentModal, setShowPaymentModal] = useState(false);
  const [selectedAssignment, setSelectedAssignment] = useState(null);
  const [paymentQueue, setPaymentQueue] = useState([]);
  const [paymentQueueIndex, setPaymentQueueIndex] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [savingPayment, setSavingPayment] = useState(false);
  const paymentRequestInFlight = useRef(false);

  const [paymentForm, setPaymentForm] = useState({
    assignmentId: '',
    declaredAmount: 0,
    paymentMethod: 'BANK_TRANSFER',
    externalRef: '',
    paymentProofUrl: '',
  });

  const [payments, setPayments] = useState([]);

  const loadEoPayments = useCallback(async ({ silent = false } = {}) => {
    if (!silent) setLoading(true);
    setError(null);
    try {
      const data = await eoService.getEoPayments();
      if (Array.isArray(data) && data.length > 0) {
        setPayments(data);
      } else {
        setPayments([]);
      }
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể tải danh sách thanh toán';
      setError(msg);
    } finally {
      if (!silent) setLoading(false);
    }
  }, []);

  const fetchShiftPayments = useCallback(async (shiftId) => {
    if (!shiftId) return;
    setLoading(true);
    setError(null);
    try {
      const data = await eoService.getShiftPayments(shiftId);
      if (Array.isArray(data) && data.length > 0) {
        setPayments(data);
      } else {
        setPayments([]);
      }
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể tải danh sách thanh toán';
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  const buildInitialFormForAssignment = useCallback((attendanceItem, preferredMethod = null) => {
    const hasBank = Boolean(attendanceItem.bankCode && attendanceItem.bankAccountNumber);
    const resolvedMethod =
      preferredMethod === 'BANK_TRANSFER'
        ? (hasBank ? 'BANK_TRANSFER' : 'CASH')
        : preferredMethod || attendanceItem.paymentMethod || (hasBank ? 'BANK_TRANSFER' : 'CASH');
    const status = attendanceItem.paymentStatus || attendanceItem.status;
    const isSupplemental = status === 'CONFIRMED_PARTIAL' || status === 'DISPUTED';
    const isPending = status === 'DECLARED_PENDING_WORKER';
    const hasClosedWorkedHours =
      Number(attendanceItem.hoursWorked) > 0 ||
      Boolean(attendanceItem.checkoutTime) ||
      Boolean(attendanceItem.shiftEndTime);
    const breakdown = hasClosedWorkedHours
      ? computeActualHoursBreakdown({
          assignment: attendanceItem,
          shift: attendanceItem.shiftEndTime
            ? { startTime: attendanceItem.shiftStartTime, endTime: attendanceItem.shiftEndTime }
            : undefined,
        })
      : null;
    const freshSuggestedAmount =
      breakdown && breakdown.actualPay > 0
        ? breakdown.actualPay
        : (attendanceItem.agreedWage ?? attendanceItem.agreedAmount ?? 0);
    const suggestedAmount = isSupplemental
      ? attendanceItem.remainingAmount
      : isPending
        ? (attendanceItem.latestDeclaredAmount ?? attendanceItem.declaredAmount)
        : freshSuggestedAmount;
    return {
      assignmentId: attendanceItem.assignmentId,
      declaredAmount: roundVndAmount(suggestedAmount ?? 0),
      paymentMethod: resolvedMethod,
      externalRef: isSupplemental
        ? `VCB-${Date.now().toString().slice(-6)}`
        : (attendanceItem.externalRef || `VCB-${Date.now().toString().slice(-6)}`),
      paymentProofUrl: isSupplemental ? '' : (attendanceItem.paymentProofUrl || ''),
    };
  }, []);

  const advanceOrClosePaymentQueue = useCallback((preferredMethod = null) => {
    if (paymentQueue.length > 0 && paymentQueueIndex < paymentQueue.length - 1) {
      const nextIdx = paymentQueueIndex + 1;
      const nextItem = paymentQueue[nextIdx];
      setPaymentQueueIndex(nextIdx);
      setSelectedAssignment(nextItem);
      setPaymentForm(buildInitialFormForAssignment(nextItem, preferredMethod));
      return true;
    }
    setShowPaymentModal(false);
    setPaymentQueue([]);
    setPaymentQueueIndex(0);
    return false;
  }, [paymentQueue, paymentQueueIndex, buildInitialFormForAssignment]);

  const handleDeclarePayment = async (e) => {
    e.preventDefault();
    if (paymentRequestInFlight.current) return;
    if (paymentForm.paymentMethod === 'BANK_TRANSFER' && !paymentForm.paymentProofUrl) {
      showToast('Hãy tải ảnh biên lai để nhân sự kiểm tra khoản chuyển tiền.', 'warning');
      return;
    }
    paymentRequestInFlight.current = true;
    setSavingPayment(true);
    try {
      const updatedPayment = await eoService.declarePayment(paymentForm);
      setPayments((prev) =>
        prev.map((p) =>
          p.assignmentId === paymentForm.assignmentId
            ? {
                ...p,
                ...(updatedPayment || {}),
                declaredAmount: updatedPayment?.declaredAmount ?? paymentForm.declaredAmount,
                paymentMethod: updatedPayment?.paymentMethod ?? paymentForm.paymentMethod,
                externalRef: updatedPayment?.externalRef ?? paymentForm.externalRef,
                paymentProofUrl: updatedPayment?.paymentProofUrl ?? paymentForm.paymentProofUrl,
                status: updatedPayment?.status ?? 'DECLARED_PENDING_WORKER',
              }
            : p
        )
      );
      window.dispatchEvent(
        new CustomEvent('cani_payment_updated', {
          detail: { assignmentId: paymentForm.assignmentId },
        })
      );
      const movedNext = advanceOrClosePaymentQueue(paymentForm.paymentMethod);
      showToast(
        movedNext
          ? 'Đã lưu! Đã chuyển sang nhân sự tiếp theo trong hàng đợi.'
          : 'Đã ghi nhận thanh toán và gửi thông báo xác nhận tới nhân sự.',
        'success'
      );
    } catch (error) {
      showToast(
        error.response?.data?.message || error.userMessage || error.message || 'Không thể ghi nhận thanh toán. Vui lòng thử lại!',
        'error'
      );
    } finally {
      paymentRequestInFlight.current = false;
      setSavingPayment(false);
    }
  };

  const handleOpenPaymentDeclarationFromAttendance = useCallback(async (attendanceItem) => {
    if (!attendanceItem || paymentRequestInFlight.current) return;
    const assignmentStatus = String(attendanceItem.assignmentStatus || '').toUpperCase();
    if (assignmentStatus === 'NO_SHOW' || assignmentStatus === 'CANCELLED') {
      showToast('Không thể khai báo trả lương cho nhân sự vắng mặt hoặc đã hủy ca.', 'warning');
      return;
    }
    if (!attendanceItem.checkinTime) {
      showToast('Nhân sự chưa điểm danh vào ca nên chưa đủ điều kiện thanh toán.', 'warning');
      return;
    }
    const status = attendanceItem.paymentStatus || attendanceItem.status;
    const isPostDisputePossible = status === 'DISPUTED' || status === 'CONFIRMED_PARTIAL';
    if (!attendanceItem.eoConfirmed && !isPostDisputePossible) {
      showToast('Cần duyệt công cho nhân sự trước khi khai báo trả lương.', 'warning');
      return;
    }
    let paymentItem = attendanceItem;
    if (status && status !== 'NOT_DECLARED') {
      paymentRequestInFlight.current = true;
      try {
        const details = await eoService.getAssignmentPayment(attendanceItem.assignmentId);
        if (details.status === 'CONFIRMED_FULL') {
          showToast('Nhân sự đã xác nhận nhận đủ tiền lương.', 'info');
          return;
        }
        if (details.status === 'DISPUTED' && (
          !['RESOLVED', 'UNVERIFIED', 'FINAL_RESOLVED'].includes(details.disputeStatus) || details.disputeOutcome !== 'EO_FAULT'
        )) {
          showToast('Khoản lương này chưa đủ điều kiện trả bổ sung. Xem kết quả trong mục Tranh chấp.', 'warning');
          return;
        }
        if (!attendanceItem.eoConfirmed && details.status !== 'DISPUTED' && details.status !== 'CONFIRMED_PARTIAL') {
          showToast('Cần duyệt công cho nhân sự trước khi khai báo trả lương.', 'warning');
          return;
        }
        paymentItem = { ...attendanceItem, ...details, paymentStatus: details.status };
      } catch {
        showToast('Không thể tải thông tin trả lương. Vui lòng thử lại.', 'error');
        return;
      } finally {
        paymentRequestInFlight.current = false;
      }
    }
    setPaymentQueue([]);
    setPaymentQueueIndex(0);
    setSelectedAssignment(paymentItem);
    setPaymentForm(buildInitialFormForAssignment(paymentItem));
    setShowPaymentModal(true);
  }, [buildInitialFormForAssignment]);

  const openPaymentQueue = useCallback((items = []) => {
    const valid = (Array.isArray(items) ? items : []).filter((item) => canEoDeclarePayment(item));
    if (valid.length === 0) {
      showToast('Không có nhân sự nào đã điểm danh, được duyệt công và chờ thanh toán.', 'warning');
      return;
    }
    setPaymentQueue(valid);
    setPaymentQueueIndex(0);
    setSelectedAssignment(valid[0]);
    setPaymentForm(buildInitialFormForAssignment(valid[0]));
    setShowPaymentModal(true);
  }, [buildInitialFormForAssignment]);

  const closePaymentModal = useCallback(() => {
    if (paymentRequestInFlight.current) return;
    setShowPaymentModal(false);
    setPaymentQueue([]);
    setPaymentQueueIndex(0);
  }, []);

  const skipPaymentQueueItem = useCallback(() => {
    advanceOrClosePaymentQueue(paymentForm.paymentMethod);
  }, [advanceOrClosePaymentQueue, paymentForm.paymentMethod]);

  useEffect(() => {
    const handlePaymentUpdated = () => {
      loadEoPayments();
    };
    window.addEventListener('cani_payment_updated', handlePaymentUpdated);
    return () => window.removeEventListener('cani_payment_updated', handlePaymentUpdated);
  }, [loadEoPayments]);

  return {
    payments,
    loading,
    error,
    setPayments,
    loadEoPayments,
    fetchShiftPayments,
    showPaymentModal,
    savingPayment,
    setShowPaymentModal,
    closePaymentModal,
    selectedAssignment,
    setSelectedAssignment,
    paymentForm,
    setPaymentForm,
    handleDeclarePayment,
    handleOpenPaymentDeclarationFromAttendance,
    openPaymentQueue,
    skipPaymentQueueItem,
    paymentQueue,
    paymentQueueIndex,
  };
}

export default usePayments;

