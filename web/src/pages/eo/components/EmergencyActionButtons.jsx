import React from 'react';
import { Zap } from 'lucide-react';
import './EmergencyDispatch.css';

/**
 * Khối checkbox xác nhận và nút thao tác cho modal điều phối khẩn cấp.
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
        Tôi đã đọc và <strong>đồng ý mở rộng phạm vi tìm nhân sự</strong> khẩn cấp cho ca này.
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
        title={!isAcknowledged ? 'Vui lòng tích xác nhận trước khi kích hoạt' : ''}
        className="emg-btn-confirm"
      >
        <Zap size={15} aria-hidden="true" />
        <span>{isBusy ? 'Đang kích hoạt...' : 'Xác nhận kích hoạt'}</span>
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
