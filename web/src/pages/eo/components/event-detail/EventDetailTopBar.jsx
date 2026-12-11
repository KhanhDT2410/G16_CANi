import React from 'react';
import { Pencil, Rocket, Save } from 'lucide-react';
import { getDynamicEventStatus } from '../../utils/eventHelpers';
import EventFlowStepper from './EventFlowStepper';

/**
 * EventDetailTopBar - Thanh điều hướng 3 bước và tác vụ nhanh cấp sự kiện.
 */
export default function EventDetailTopBar({
  event,
  activeShiftCount = 0,
  selectedShift = null,
  onBack,
  onSaveDraftToast,
  onOpenConfirmPublish,
  onOpenShiftWorkspace,
  onOpenEditEvent,
}) {
  const isDraft = event?.status === 'DRAFT';
  const dynEvt = getDynamicEventStatus(event);
  const isEndedOrCancelled =
    dynEvt.code === 'COMPLETED' ||
    dynEvt.code === 'CANCELLED' ||
    event?.status === 'COMPLETED' ||
    event?.status === 'CANCELLED';
  const canOpenShift = Boolean(!isDraft && selectedShift && onOpenShiftWorkspace);

  return (
    <div className="ed-topbar">
      <div className="ed-topbar-left">
        <EventFlowStepper
          currentStep={2}
          eventName={event?.name || 'Chi tiết sự kiện'}
          shiftName={selectedShift?.jobType || 'Chi tiết ca'}
          canOpenShift={canOpenShift}
          onGoToList={onBack}
          onGoToShift={() => canOpenShift && onOpenShiftWorkspace(selectedShift)}
        />
      </div>

      <div className="ed-topbar-actions">
        {isDraft &&
          (dynEvt.isExpiredDraft ? (
            <span className="ed-expired-draft-pill">
              Bản nháp quá giờ
            </span>
          ) : (
            <>
              <button type="button" className="ed-btn-secondary" onClick={onSaveDraftToast}>
                <Save size={14} aria-hidden="true" />
                <span>Lưu nháp</span>
              </button>
              {onOpenConfirmPublish && activeShiftCount > 0 && (
                <button
                  type="button"
                  className="ed-btn-primary"
                  onClick={() => onOpenConfirmPublish(event)}
                >
                  <Rocket size={14} aria-hidden="true" />
                  <span>Đăng tuyển</span>
                </button>
              )}
            </>
          ))}

        {!isEndedOrCancelled && onOpenEditEvent && (
          <button type="button" className="ed-btn-secondary" onClick={() => onOpenEditEvent(event)}>
            <Pencil size={14} aria-hidden="true" />
            <span>Chỉnh sửa</span>
          </button>
        )}
      </div>
    </div>
  );
}
