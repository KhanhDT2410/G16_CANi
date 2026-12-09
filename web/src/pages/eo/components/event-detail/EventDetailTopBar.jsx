import React from 'react';
import { ArrowLeft, Pencil, QrCode, Rocket, Save } from 'lucide-react';
import { getDynamicEventStatus } from '../../utils/eventHelpers';

/**
 * EventDetailTopBar - Thanh điều hướng và tác vụ nhanh cấp sự kiện.
 */
export default function EventDetailTopBar({
  event,
  activeShiftCount = 0,
  selectedShift = null,
  onBack,
  onSaveDraftToast,
  onOpenConfirmPublish,
  onOpenShiftQr,
  onOpenShiftWorkspace,
  onOpenEditEvent,
}) {
  const isDraft = event?.status === 'DRAFT';
  const dynEvt = getDynamicEventStatus(event);

  return (
    <div className="ed-topbar">
      <div className="ed-topbar-left">
        <button type="button" className="ed-back-btn" onClick={onBack}>
          <ArrowLeft size={15} aria-hidden="true" />
          <span>Quay lại danh sách sự kiện</span>
        </button>
      </div>

      <div className="ed-topbar-actions">
        {isDraft &&
          (dynEvt.isExpiredDraft ? (
            <span className="ed-expired-draft-pill">
              Bản nháp đã qua giờ — hãy sửa lại thời gian
            </span>
          ) : (
            <>
              <button type="button" className="ed-btn-secondary" onClick={onSaveDraftToast}>
                <Save size={14} aria-hidden="true" />
                <span>Lưu Bản Nháp</span>
              </button>
              {onOpenConfirmPublish && activeShiftCount > 0 && (
                <button
                  type="button"
                  className="ed-btn-primary"
                  onClick={() => onOpenConfirmPublish(event)}
                >
                  <Rocket size={14} aria-hidden="true" />
                  <span>Đăng Tuyển Ngay</span>
                </button>
              )}
            </>
          ))}

        {!isDraft && selectedShift && (onOpenShiftQr || onOpenShiftWorkspace) && (
          <button
            type="button"
            className="ed-btn-qr"
            onClick={() =>
              onOpenShiftQr ? onOpenShiftQr(selectedShift, event) : onOpenShiftWorkspace?.(selectedShift)
            }
          >
            <QrCode size={14} aria-hidden="true" />
            <span>Điểm Danh &amp; Mã QR</span>
          </button>
        )}

        {onOpenEditEvent && (
          <button type="button" className="ed-btn-secondary" onClick={() => onOpenEditEvent(event)}>
            <Pencil size={14} aria-hidden="true" />
            <span>Chỉnh sửa sự kiện</span>
          </button>
        )}
      </div>
    </div>
  );
}
