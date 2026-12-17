import React, { useEffect, useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import BaseModal from '../../../components/common/BaseModal';
import { showToast } from '../../../components/common/Toast';
import { eoService } from '../../../services/eoService';
import { getShiftStaffingSummary } from '../utils/eventHelpers';
import EmergencyConsequencesCallout from './EmergencyConsequencesCallout';
import EmergencyRadiusSelector from './EmergencyRadiusSelector';
import EmergencyShiftInfoCard from './EmergencyShiftInfoCard';
import EmergencyAdvancedOptions from './EmergencyAdvancedOptions';
import EmergencyActionButtons from './EmergencyActionButtons';
import './EmergencyDispatch.css';

/**
 * Modal xác nhận kích hoạt mới hoặc cập nhật cấu hình quét lại điều phối khẩn cấp.
 */
export default function EmergencyDispatchConfirmModal({
  isOpen,
  shift,
  event,
  onClose,
  onConfirm,
  onSuccess,
  onReloadEvents,
  isSubmitting: externalSubmitting = false,
  isAutoPrompt = true,
  isRedispatch = false,
}) {
  const summary = getShiftStaffingSummary(shift || {}, event || {});
  const defaultRadius = Math.min(
    20,
    Math.max(
      5,
      isRedispatch
        ? summary.emergencyRadiusKm || summary.defaultRadiusKm || 15
        : summary.defaultRadiusKm || 15
    )
  );

  const [radiusKm, setRadiusKm] = useState(defaultRadius);
  const [emergencyBonus, setEmergencyBonus] = useState(summary.emergencyBonus || 0);
  const [isAcknowledged, setIsAcknowledged] = useState(false);
  const [localSubmitting, setLocalSubmitting] = useState(false);

  const shiftBonus = Number(shift?.emergencyBonus || 0);

  useEffect(() => {
    if (isOpen) {
      setRadiusKm(defaultRadius);
      setEmergencyBonus(shiftBonus);
      setIsAcknowledged(false);
      setLocalSubmitting(false);
    }
  }, [isOpen, defaultRadius, shift?.shiftId, shiftBonus]);

  if (!isOpen || !shift) return null;

  const isBusy = externalSubmitting || localSubmitting;
  const wageFormatted = shift.hourlyWage
    ? new Intl.NumberFormat('vi-VN').format(shift.hourlyWage) + ' đ/giờ'
    : 'Theo thỏa thuận';

  const handleFormSubmit = async (e) => {
    e.preventDefault();
    if (isBusy || !isAcknowledged) return;

    const payload = {
      radiusKm: Number(radiusKm),
      emergencyBonus: Number(emergencyBonus || 0),
    };

    if (onConfirm) {
      onConfirm(payload);
      return;
    }

    setLocalSubmitting(true);
    try {
      const result = isRedispatch
        ? await eoService.redispatchEmergencyDispatch(shift.shiftId, payload)
        : await eoService.enableEmergencyDispatch(shift.shiftId, payload);
      const dispatched = Number(result?.dispatchedCount || 0);
      const appliedRadius = Number(result?.effectiveRadiusKm || radiusKm);

      const msg = dispatched > 0
        ? `Đã ${isRedispatch ? 'quét lại' : 'kích hoạt'} điều phối khẩn cấp (${appliedRadius} km): Gửi ${dispatched} đề xuất đến Nhân sự phù hợp.`
        : `Đã cập nhật phạm vi điều phối (${appliedRadius} km) · Chưa tìm được Nhân sự phù hợp.`;
      showToast(msg, dispatched > 0 ? 'success' : 'info');

      onSuccess?.(shift.shiftId, result);
      await onReloadEvents?.();
      onClose?.();
    } catch (err) {
      showToast(err?.response?.data?.message || err?.message || 'Không thể kích hoạt điều phối khẩn cấp.', 'error');
      await onReloadEvents?.();
      onClose?.();
    } finally {
      setLocalSubmitting(false);
    }
  };

  const eyebrowBadge = (
    <span className="emg-eyebrow-badge">
      <AlertTriangle size={12} aria-hidden="true" />
      <span>
        {isRedispatch
          ? 'CẬP NHẬT & TÌM LẠI • ĐIỀU PHỐI KHẨN CẤP'
          : isAutoPrompt
            ? 'LƯU Ý KHI KÍCH HOẠT • TỰ ĐỘNG ĐỀ XUẤT'
            : 'LƯU Ý KHI KÍCH HOẠT • ĐIỀU PHỐI KHẨN CẤP'}
      </span>
    </span>
  );

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={() => !isBusy && onClose?.()}
      disableClose={isBusy}
      size="md"
      tone="danger"
      titleId="emergency-warning-title"
      eyebrow={eyebrowBadge}
      title={
        isRedispatch
          ? 'Mở Rộng Phạm Vi & Quét Lại Điều Phối Khẩn Cấp'
          : 'Kích Hoạt Điều Phối Nhân Sự Khẩn Cấp'
      }
      footer={
        <EmergencyActionButtons
          renderButtonsOnly
          formId="emergency-dispatch-form"
          isAcknowledged={isAcknowledged}
          onToggleAcknowledge={setIsAcknowledged}
          isBusy={isBusy}
          onCancel={() => !isBusy && onClose?.()}
        />
      }
    >
      <EmergencyShiftInfoCard shift={shift} event={event} summary={summary} wageFormatted={wageFormatted} />

      <form id="emergency-dispatch-form" onSubmit={handleFormSubmit} className="emg-form">
        <EmergencyRadiusSelector radiusKm={radiusKm} onChange={setRadiusKm} disabled={isBusy} />

        <EmergencyAdvancedOptions
          emergencyBonus={emergencyBonus}
          onChangeEmergencyBonus={setEmergencyBonus}
          disabled={isBusy}
        />

        <EmergencyConsequencesCallout
          radiusKm={radiusKm}
          wageFormatted={wageFormatted}
          emergencyBonus={emergencyBonus}
        />

        <EmergencyActionButtons
          renderCheckboxOnly
          isAcknowledged={isAcknowledged}
          onToggleAcknowledge={setIsAcknowledged}
          isBusy={isBusy}
          onCancel={() => !isBusy && onClose?.()}
        />
      </form>
    </BaseModal>
  );
}
