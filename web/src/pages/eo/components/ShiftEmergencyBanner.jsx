import React, { useEffect, useState } from 'react';
import { CheckCircle2, PowerOff, QrCode, RefreshCw } from 'lucide-react';
import StatusBadge from '../../../components/common/StatusBadge';
import { showToast } from '../../../components/common/Toast';
import { eoService } from '../../../services/eoService';
import { getShiftStaffingSummary } from '../utils/eventHelpers';
import { openEmergencyPromptForShift } from '../utils/emergencyPrompt';
import './EmergencyDispatch.css';

/**
 * ShiftEmergencyBanner (Ticket EO-009)
 * Live Dispatch Status Bar kèm đếm ngược cooldown quét lại và lối tắt Mời trực tiếp.
 */
export default function ShiftEmergencyBanner({
  shift,
  event,
  localDispatchResult = null,
  onReloadEvents = null,
  onOpenInvite = null,
}) {
  const [disabling, setDisabling] = useState(false);
  const [nowTick, setNowTick] = useState(() => Date.now());
  const summary = getShiftStaffingSummary(shift, event, new Date(nowTick));
  const cooldownSeconds = Number(summary.emergencyCooldownRemainingSeconds || 0);

  useEffect(() => {
    if (!summary.isEmergency || cooldownSeconds <= 0) return undefined;
    const timer = setInterval(() => setNowTick(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [summary.isEmergency, cooldownSeconds]);

  if (summary.missing <= 0 || summary.isDraft || summary.isCancelled || summary.isCompleted) {
    if (
      localDispatchResult &&
      summary.missing <= 0 &&
      !summary.isDraft &&
      !summary.isCancelled &&
      !summary.isCompleted
    ) {
      return (
        <div className="emg-banner is-filled">
          <div className="emg-banner-filled-text">
            <CheckCircle2 size={16} aria-hidden="true" />
            <span>
              Đã bù đủ nhân sự ({summary.confirmed}/{summary.required}) — Điều phối khẩn cấp đã tự động kết thúc.
            </span>
          </div>
        </div>
      );
    }
    return null;
  }

  if (!summary.isEmergency) return null;

  const resolvedHasCandidates =
    localDispatchResult && typeof localDispatchResult.hasCandidates === 'boolean'
      ? localDispatchResult.hasCandidates
      : summary.hasCandidates;

  const emergencyStatusLabel = resolvedHasCandidates
    ? `Đang điều phối (${summary.emergencyRadiusKm} km)`
    : `Đã bật (${summary.emergencyRadiusKm} km) · Chưa thấy ứng viên`;

  const handleDisableEmergency = async () => {
    if (disabling || !shift?.shiftId) return;
    setDisabling(true);
    try {
      await eoService.disableEmergencyDispatch(shift.shiftId);
      showToast('Đã tắt chế độ điều phối khẩn cấp cho ca làm việc.', 'info');
      if (onReloadEvents) {
        await onReloadEvents();
      } else if (typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent('cani_eo_reload_events'));
      }
    } catch (err) {
      showToast(err?.response?.data?.message || err?.message || 'Không thể tắt điều phối khẩn cấp.', 'error');
    } finally {
      setDisabling(false);
    }
  };

  return (
    <div className="emg-banner">
      <div className="emg-banner-info">
        <div className="emg-banner-headline">
          <span>{summary.summaryLine}</span>
          <StatusBadge tone={resolvedHasCandidates ? 'danger' : 'warning'} size="sm" dot>
            {emergencyStatusLabel}
          </StatusBadge>
        </div>

        <div className="emg-banner-chips">
          {summary.emergencyBonus > 0 && (
            <span className="emg-banner-chip is-bonus">
              +{new Intl.NumberFormat('vi-VN').format(summary.emergencyBonus)} đ/suất
            </span>
          )}
        </div>
      </div>

      <div className="emg-banner-actions">
        {!summary.isInviteMode && (
          <>
            {onOpenInvite && (
              <button
                type="button"
                className="emg-banner-btn is-invite"
                onClick={() => onOpenInvite(shift, event)}
              >
                <QrCode size={14} aria-hidden="true" />
                <span>Mời QR/Mã</span>
              </button>
            )}

            <button
              type="button"
              disabled={!summary.canRedispatchEmergency || disabling}
              title={
                summary.canRedispatchEmergency
                  ? 'Mở rộng bán kính / tăng phụ cấp và quét lại'
                  : `Vui lòng chờ ${cooldownSeconds} giây trước khi quét lại`
              }
              onClick={() =>
                openEmergencyPromptForShift(shift.shiftId, event?.eventId || shift.eventId, 'redispatch')
              }
              className="emg-banner-btn is-redispatch"
            >
              <RefreshCw size={13} aria-hidden="true" />
              <span>{summary.canRedispatchEmergency ? 'Mở rộng / Quét lại' : `Chờ ${cooldownSeconds}s`}</span>
            </button>

            <button
              type="button"
              disabled={disabling}
              onClick={handleDisableEmergency}
              className="emg-banner-btn"
            >
              <PowerOff size={13} aria-hidden="true" />
              <span>{disabling ? 'Đang tắt...' : 'Tắt khẩn cấp'}</span>
            </button>
          </>
        )}
      </div>
    </div>
  );
}
