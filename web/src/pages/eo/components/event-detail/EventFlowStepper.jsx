import React from 'react';
import { ChevronRight } from 'lucide-react';
import './EventFlowStepper.css';

/**
 * EventFlowStepper - Thanh điều hướng 3 bước:
 * 1. Danh sách sự kiện -> 2. Chi tiết sự kiện -> 3. Chi tiết ca
 */
export default function EventFlowStepper({
  currentStep = 2,
  eventName = '',
  shiftName = '',
  canOpenShift = false,
  onGoToList,
  onGoToEvent,
  onGoToShift,
}) {
  const step3Clickable = currentStep === 2 && canOpenShift && typeof onGoToShift === 'function';

  return (
    <nav className="ed-flow-stepper" aria-label="Tiến trình sự kiện">
      <button
        type="button"
        className="ed-flow-step is-clickable"
        onClick={onGoToList}
        title="Quay lại danh sách sự kiện"
      >
        <span className="ed-flow-num is-done">1</span>
        <span className="ed-flow-text">Danh sách sự kiện</span>
      </button>

      <ChevronRight size={14} className="ed-flow-sep" aria-hidden="true" />

      {currentStep === 3 && onGoToEvent ? (
        <button
          type="button"
          className="ed-flow-step is-clickable"
          onClick={onGoToEvent}
          title={eventName || 'Quay lại chi tiết sự kiện'}
        >
          <span className="ed-flow-num is-done">2</span>
          <span className="ed-flow-text">{eventName || 'Chi tiết sự kiện'}</span>
        </button>
      ) : (
        <span
          className={`ed-flow-step ${currentStep === 2 ? 'is-active' : ''}`}
          title={eventName || 'Chi tiết sự kiện'}
        >
          <span className="ed-flow-num">2</span>
          <span className="ed-flow-text">{eventName || 'Chi tiết sự kiện'}</span>
        </span>
      )}

      <ChevronRight size={14} className="ed-flow-sep" aria-hidden="true" />

      {step3Clickable ? (
        <button
          type="button"
          className="ed-flow-step is-clickable"
          onClick={onGoToShift}
          title={shiftName ? `Mở chi tiết ca ${shiftName}` : 'Mở chi tiết ca'}
        >
          <span className="ed-flow-num">3</span>
          <span className="ed-flow-text">{shiftName || 'Chi tiết ca'}</span>
        </button>
      ) : (
        <span
          className={`ed-flow-step ${currentStep === 3 ? 'is-active' : 'is-muted'}`}
          title={shiftName || 'Chi tiết ca'}
        >
          <span className="ed-flow-num">3</span>
          <span className="ed-flow-text">{shiftName || 'Chi tiết ca'}</span>
        </span>
      )}
    </nav>
  );
}
