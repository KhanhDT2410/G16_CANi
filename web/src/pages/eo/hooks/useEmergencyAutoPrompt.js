import { useState, useEffect, useRef } from 'react';
import { getShiftStaffingSummary } from '../utils/eventHelpers';
import {
  clearEmergencyPromptDismissed,
  isEmergencyPromptDismissed,
  markEmergencyPromptDismissed,
} from '../utils/emergencyPrompt';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';

const AUTO_PROMPT_CASCADE_COOLDOWN_MS = 60_000;

/**
 * Custom hook tự động kiểm tra ca làm việc sắp diễn ra mà chưa đủ người
 * và đề xuất Popup mở rộng phạm vi tìm kiếm khẩn cấp cho Event Organizer.
 */
export function useEmergencyAutoPrompt({ events = [], onReloadEvents }) {
  const [promptTarget, setPromptTarget] = useState(null); // { shift, event }
  const [isSubmitting, setIsSubmitting] = useState(false);
  const activePromptIdRef = useRef(null);
  const pendingPromptShiftIdRef = useRef(null);
  const autoPromptedShiftIdsRef = useRef(new Set());
  const lastAutoPromptCompletedAtRef = useRef(0);

  // Lắng nghe sự kiện mở popup từ thông báo chuông hoặc nút Kích hoạt / Quét lại
  useEffect(() => {
    const handleOpenPrompt = (e) => {
      const shiftId = e.detail?.shiftId != null ? String(e.detail.shiftId).trim() : '';
      const mode = e.detail?.mode === 'redispatch' ? 'redispatch' : 'trigger';
      if (!shiftId) return;
      clearEmergencyPromptDismissed(shiftId);
      autoPromptedShiftIdsRef.current.delete(shiftId);
      let foundPair = null;
      if (Array.isArray(events)) {
        for (const evt of events) {
          if (!evt || !Array.isArray(evt.shifts)) continue;
          const s = evt.shifts.find((item) => String(item.shiftId) === shiftId);
          if (s) {
            foundPair = { shift: s, event: evt, mode };
            break;
          }
        }
      }

      if (foundPair) {
        const summary = getShiftStaffingSummary(foundPair.shift, foundPair.event, new Date());
        if (mode === 'redispatch') {
          if (!summary.isEmergency || !summary.canRedispatchEmergency) {
            showToast(
              summary.emergencyCooldownRemainingSeconds > 0
                ? `Vui lòng chờ ${summary.emergencyCooldownRemainingSeconds} giây trước khi quét lại.`
                : 'Ca làm việc hiện không ở trạng thái có thể quét lại khẩn cấp.',
              'info'
            );
            return;
          }
          activePromptIdRef.current = foundPair.shift.shiftId;
          setPromptTarget(foundPair);
          pendingPromptShiftIdRef.current = null;
          return;
        }

        const allowManualNow = summary.canTriggerEmergency && (summary.withinManualWindow || summary.isInProgress);
        if (!allowManualNow || summary.isEmergency || summary.isInviteMode) {
          showToast(
            summary.isEmergency
              ? 'Ca làm việc đang được điều phối khẩn cấp.'
              : !summary.withinManualWindow && summary.canTriggerEmergency
                ? 'Chỉ có thể kích hoạt điều phối khẩn cấp trong vòng 24 giờ trước giờ bắt đầu ca.'
                : summary.emergencyBlockReason || 'Ca làm việc hiện không đủ điều kiện kích hoạt khẩn cấp thủ công.',
            'info'
          );
          pendingPromptShiftIdRef.current = null;
          return;
        }
        activePromptIdRef.current = foundPair.shift.shiftId;
        setPromptTarget(foundPair);
        pendingPromptShiftIdRef.current = null;
      } else {
        pendingPromptShiftIdRef.current = shiftId;
      }
    };

    const handleReloadSignal = () => {
      onReloadEvents?.();
    };

    window.addEventListener('cani_open_emergency_prompt', handleOpenPrompt);
    window.addEventListener('cani_eo_reload_events', handleReloadSignal);
    return () => {
      window.removeEventListener('cani_open_emergency_prompt', handleOpenPrompt);
      window.removeEventListener('cani_eo_reload_events', handleReloadSignal);
    };
  }, [events, onReloadEvents]);

  useEffect(() => {
    if (!Array.isArray(events) || events.length === 0) return;
    if (promptTarget) return; // Đang hiển thị popup cho một ca, không ghi đè

    // Nếu có ca đang chờ kích hoạt từ Notification Bell
    if (pendingPromptShiftIdRef.current) {
      const pendingId = String(pendingPromptShiftIdRef.current);
      for (const evt of events) {
        if (!evt || !Array.isArray(evt.shifts)) continue;
        const shift = evt.shifts.find((s) => String(s.shiftId) === pendingId);
        if (shift) {
          pendingPromptShiftIdRef.current = null;
          const summary = getShiftStaffingSummary(shift, evt, new Date());
          const allowManualNow = summary.canTriggerEmergency && (summary.withinManualWindow || summary.isInProgress);
          if (!allowManualNow || summary.isEmergency || summary.isInviteMode) {
            showToast(
              summary.isEmergency
                ? 'Ca làm việc đang được điều phối khẩn cấp.'
                : !summary.withinManualWindow && summary.canTriggerEmergency
                  ? 'Chỉ có thể kích hoạt điều phối khẩn cấp trong vòng 24 giờ trước giờ bắt đầu ca.'
                  : summary.emergencyBlockReason || 'Ca làm việc hiện không đủ điều kiện kích hoạt khẩn cấp thủ công.',
              'info'
            );
            return;
          }
          activePromptIdRef.current = shift.shiftId;
          setPromptTarget({ shift, event: evt });
          return;
        }
      }
    }

    // Tránh bật nối tiếp popup thứ 2 ngay sau khi EO vừa đóng/xác nhận popup trước
    if (Date.now() - lastAutoPromptCompletedAtRef.current < AUTO_PROMPT_CASCADE_COOLDOWN_MS) {
      return;
    }

    const now = new Date();
    const candidatePairs = [];

    for (const evt of events) {
      if (!evt || !Array.isArray(evt.shifts)) continue;
      for (const shift of evt.shifts) {
        if (!shift || !shift.shiftId) continue;
        const summary = getShiftStaffingSummary(shift, evt, now);

        // Điều kiện tự động đề xuất: Ca sắp bắt đầu + thiếu người + chưa bật khẩn cấp + đủ điều kiện bật
        if (summary.nearStartUnderstaffed && summary.canTriggerEmergency && !summary.isEmergency) {
          const idKey = String(shift.shiftId);
          if (!autoPromptedShiftIdsRef.current.has(idKey) && !isEmergencyPromptDismissed(idKey)) {
            candidatePairs.push({
              shift,
              event: evt,
              startTime: new Date(shift.startTime).getTime(),
            });
          }
        }
      }
    }

    if (candidatePairs.length > 0) {
      // Ưu tiên ca sắp diễn ra sớm nhất
      candidatePairs.sort((a, b) => a.startTime - b.startTime);
      const chosen = candidatePairs[0];
      const chosenId = String(chosen.shift.shiftId);

      if (activePromptIdRef.current !== chosen.shift.shiftId) {
        activePromptIdRef.current = chosen.shift.shiftId;
        autoPromptedShiftIdsRef.current.add(chosenId);
        setPromptTarget({ shift: chosen.shift, event: chosen.event });
      }
    }
  }, [events, promptTarget]);

  const handleAccept = async (shiftId, optionsOrRadius) => {
    const isRedispatch = promptTarget?.mode === 'redispatch';
    const radiusKm = typeof optionsOrRadius === 'object' ? optionsOrRadius?.radiusKm : optionsOrRadius;
    setIsSubmitting(true);
    try {
      const result = isRedispatch
        ? await eoService.redispatchEmergencyDispatch(shiftId, optionsOrRadius)
        : await eoService.enableEmergencyDispatch(shiftId, optionsOrRadius);
      const dispatched = Number(result?.dispatchedCount || 0);
      const appliedRadius = Number(result?.effectiveRadiusKm || radiusKm || 15);

      if (dispatched > 0) {
        showToast(
          `Đã ${isRedispatch ? 'quét lại' : 'kích hoạt'} điều phối khẩn cấp (${appliedRadius} km): Gửi ${dispatched} đề xuất đến Nhân sự phù hợp.`,
          'success'
        );
      } else {
        showToast(
          `Đã mở rộng phạm vi điều phối (${appliedRadius} km) · Chưa tìm được Nhân sự phù hợp ngay lúc này.`,
          'info'
        );
      }

      if (shiftId) {
        markEmergencyPromptDismissed(shiftId);
        autoPromptedShiftIdsRef.current.add(String(shiftId));
      }
      lastAutoPromptCompletedAtRef.current = Date.now();
      setPromptTarget(null);
      activePromptIdRef.current = null;
      await onReloadEvents?.();
    } catch (err) {
      const msg = err?.response?.data?.message || err?.message || 'Không thể kích hoạt điều phối khẩn cấp.';
      showToast(msg, 'error');
      lastAutoPromptCompletedAtRef.current = Date.now();
      setPromptTarget(null);
      activePromptIdRef.current = null;
      await onReloadEvents?.();
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleDecline = (shiftId) => {
    if (shiftId) {
      markEmergencyPromptDismissed(shiftId);
      autoPromptedShiftIdsRef.current.add(String(shiftId));
    }
    lastAutoPromptCompletedAtRef.current = Date.now();
    setPromptTarget(null);
    activePromptIdRef.current = null;
    showToast('Đã giữ nguyên trạng thái tìm kiếm ban đầu của ca làm việc.', 'info');
  };

  return {
    promptTarget,
    isSubmitting,
    handleAccept,
    handleDecline,
  };
}
