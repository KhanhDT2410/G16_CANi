import React from 'react';
import { Zap } from 'lucide-react';
import './EmergencyDispatch.css';

/**
 * EmergencyActionButtons (Ticket EO-010 Tiêu chí 2)
 */
export default function EmergencyActionButtons({
  isAcknowledged,
  onToggleAcknowledge,
  isBusy,
  onCancel,
  formId = 'emergency-dispatch-form',
  renderButtonsOnly = false,
  renderCheckboxOnly = false,
}) {
  const checkboxNode = (
    <label className={`emg-ack-label ${isAcknowledged ? 'is-checked' : ''}`}>
      <input
        type="checkbox"
        checked={isAcknowledged}
        onChange={(e) => onToggleAcknowledge(e.target.checked)}
        disabled={isBusy}
      />
      <span className="emg-ack-text">
        Tôi đã đọc, hiểu rõ và <strong>đồng ý với các hệ quả</strong> khi mở rộng bán kính và nới lỏng điều kiện tìm kiếm khẩn cấp cho ca này.
      </span>
    </label>
  );

  const buttonsNode = (
    <div className="emg-actions-row">
      <button type="button" onClick={onCancel} disabled={isBusy} className="emg-btn-cancel">
        Hủy bỏ
      </button>
      <button
        type="submit"
        form={formId}
        disabled={isBusy || !isAcknowledged}
        title={!isAcknowledged ? 'Vui lòng tích xác nhận đã hiểu hệ quả trước khi kích hoạt' : ''}
        className="emg-btn-confirm"
      >
        <Zap size={15} aria-hidden="true" />
        <span>{isBusy ? 'Đang kích hoạt...' : 'Tôi hiểu và đồng ý kích hoạt'}</span>
      </button>
    </div>
  );

  if (renderCheckboxOnly) return checkboxNode;
  if (renderButtonsOnly) return buttonsNode;

  return (
    <>
      {checkboxNode}
      {buttonsNode}
    </>
  );
}
