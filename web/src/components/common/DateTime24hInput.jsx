import { useId, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Clock, Minus, Plus } from 'lucide-react';
import {
  buildDateTime24hValue,
  extractDateOnly,
  parseDateTime24hParts,
} from './dateTime24hHelpers';
import './DateTime24hInput.css';

const QUICK_MINUTES = ['00', '15', '30', '45'];
const VIEWPORT_MARGIN = 8;
const POPOVER_GAP = 6;
const WHEEL_STEP_INTERVAL = 75;
const TIME_PARTS = [
  { key: 'hour', label: 'Giờ', max: 23 },
  { key: 'minute', label: 'Phút', max: 59 },
];

const isValidPart = (digits, max) => /^\d{1,2}$/.test(digits) && Number(digits) <= max;

function TimePartInput({ id, label, max, digits, onChange, onBlur, onStep, showStepButtons }) {
  const inputRef = useRef(null);
  const lastWheelStep = useRef(null);
  const invalid = digits !== '' && !isValidPart(digits, max);
  const rangeId = `${id}-range`;

  useLayoutEffect(() => {
    const input = inputRef.current;
    const handleWheel = (event) => {
      if (event.ctrlKey || event.shiftKey || Math.abs(event.deltaX) >= Math.abs(event.deltaY)) return;

      event.preventDefault();
      const direction = event.deltaY < 0 ? 1 : -1;
      const previous = lastWheelStep.current;
      if (previous?.direction === direction && event.timeStamp - previous.time < WHEEL_STEP_INTERVAL) return;

      lastWheelStep.current = { direction, time: event.timeStamp };
      onStep(direction);
    };

    input.addEventListener('wheel', handleWheel, { passive: false });
    return () => input.removeEventListener('wheel', handleWheel);
  }, [onStep]);

  return (
    <div className="dt24-part">
      <div className="dt24-part-label">
        <label htmlFor={id}>{label}</label>
        <span id={rangeId} className={invalid ? 'is-invalid' : undefined}>00–{max}</span>
      </div>
      <div className="dt24-part-control">
        <input
          ref={inputRef}
          id={id}
          type="text"
          inputMode="numeric"
          maxLength={2}
          className="dt24-time-field"
          value={digits}
          aria-invalid={invalid}
          aria-describedby={rangeId}
          onFocus={(event) => event.target.select()}
          onChange={onChange}
          onBlur={onBlur}
        />
        {showStepButtons && (
          <>
            <button type="button" aria-label="Giảm một giờ" onClick={() => onStep(-1)}>
              <Minus size={14} aria-hidden="true" />
            </button>
            <button type="button" aria-label="Tăng một giờ" onClick={() => onStep(1)}>
              <Plus size={14} aria-hidden="true" />
            </button>
          </>
        )}
      </div>
    </div>
  );
}

export default function DateTime24hInput({
  value = '',
  onChange,
  min,
  max,
  required = false,
  disabled = false,
  className = '',
  style,
  ariaLabelPrefix = 'Thời gian',
}) {
  const pickerId = useId();
  const triggerRef = useRef(null);
  const popoverRef = useRef(null);
  const [pickerOpen, setPickerOpen] = useState(false);
  const [draft, setDraft] = useState(null);
  const open = pickerOpen && !disabled;

  const { datePart, hour, minute } = parseDateTime24hParts(value);
  const minDate = extractDateOnly(min);
  const maxDate = extractDateOnly(max);
  const time = { hour, minute };

  useLayoutEffect(() => {
    if (!open) return;

    const trigger = triggerRef.current;
    const popover = popoverRef.current;

    const positionPopover = () => {
      const anchor = trigger.getBoundingClientRect();
      const { width, height } = popover.getBoundingClientRect();
      const viewportWidth = document.documentElement.clientWidth;
      const viewportHeight = document.documentElement.clientHeight;
      const below = viewportHeight - anchor.bottom - POPOVER_GAP;
      const above = anchor.top - POPOVER_GAP;
      const preferredTop = height <= below - VIEWPORT_MARGIN || below >= above
        ? anchor.bottom + POPOVER_GAP
        : above - height;
      const left = Math.min(Math.max(anchor.right - width, VIEWPORT_MARGIN), viewportWidth - width - VIEWPORT_MARGIN);
      const top = Math.min(Math.max(preferredTop, VIEWPORT_MARGIN), viewportHeight - height - VIEWPORT_MARGIN);

      popover.style.left = `${left}px`;
      popover.style.top = `${top}px`;
    };

    const handleOutside = (event) => {
      if (!popover.contains(event.target) && !trigger.contains(event.target)) {
        popover.querySelector('input:focus')?.blur();
        setPickerOpen(false);
      }
    };

    positionPopover();
    popover.focus({ preventScroll: true });
    const observer = new ResizeObserver(positionPopover);
    observer.observe(popover);
    document.addEventListener('pointerdown', handleOutside);
    window.addEventListener('resize', positionPopover);
    window.addEventListener('scroll', positionPopover, true);
    return () => {
      observer.disconnect();
      document.removeEventListener('pointerdown', handleOutside);
      window.removeEventListener('resize', positionPopover);
      window.removeEventListener('scroll', positionPopover, true);
    };
  }, [open]);

  const closePicker = () => {
    popoverRef.current?.querySelector('input:focus')?.blur();
    setPickerOpen(false);
    triggerRef.current?.focus({ preventScroll: true });
  };

  const applyTime = (nextHour, nextMinute) => {
    const now = new Date();
    const today = [now.getFullYear(), now.getMonth() + 1, now.getDate()]
      .map((part) => String(part).padStart(2, '0')).join('-');
    const targetDate = datePart || minDate || (maxDate && maxDate < today ? maxDate : today);
    const nextValue = buildDateTime24hValue(targetDate, nextHour, nextMinute);
    if (nextValue !== buildDateTime24hValue(datePart, hour, minute)) onChange?.(nextValue);
  };

  const applyPart = (key, digits) => {
    const next = { ...time, [key]: digits };
    applyTime(next.hour, next.minute);
  };

  const handlePartChange = ({ key, max }, event) => {
    const digits = event.target.value.replace(/\D/g, '');
    setDraft({ key, digits });
    if (digits.length === 2 && isValidPart(digits, max)) applyPart(key, digits);
  };

  const finishPartEdit = ({ key, max }) => {
    if (draft?.key === key && isValidPart(draft.digits, max)) applyPart(key, draft.digits);
    setDraft(null);
  };

  const pendingPart = (key, max) => draft?.key === key && isValidPart(draft.digits, max)
    ? draft.digits
    : time[key];

  const stepPart = ({ key, max }, step) => {
    const next = { hour: pendingPart('hour', 23), minute: pendingPart('minute', 59) };
    next[key] = Math.max(0, Math.min(max, Number(next[key]) + step));
    setDraft(null);
    applyTime(next.hour, next.minute);
  };

  const handlePickerKey = (event) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      closePicker();
    } else if (event.key === 'Enter' && event.target.tagName === 'INPUT') {
      event.preventDefault();
      if (event.target.getAttribute('aria-invalid') !== 'true') closePicker();
    }
  };

  return (
    <div
      className={`dt24-wrapper ${disabled ? 'is-disabled' : ''} ${open ? 'is-open' : ''} ${className}`.trim()}
      style={style}
    >
      <input
        type="date"
        className="dt24-date"
        min={minDate}
        max={maxDate}
        required={required}
        disabled={disabled}
        value={datePart}
        aria-label={`${ariaLabelPrefix} - Ngày`}
        onChange={(event) => onChange?.(buildDateTime24hValue(event.target.value, hour, minute))}
      />
      <span className="dt24-divider" aria-hidden="true" />
      <button
        ref={triggerRef}
        type="button"
        disabled={disabled}
        className={`dt24-time-trigger ${open ? 'is-open' : ''}`}
        aria-haspopup="dialog"
        aria-expanded={open}
        aria-controls={open ? pickerId : undefined}
        aria-label={`${ariaLabelPrefix} - Chọn giờ (${hour}:${minute})`}
        onClick={() => {
          if (open) closePicker();
          else {
            setDraft(null);
            setPickerOpen(true);
          }
        }}
      >
        <Clock size={14} strokeWidth={2.2} className="dt24-time-icon" aria-hidden="true" />
        {hour}:{minute}
      </button>
      {open && createPortal(
        <div
          id={pickerId}
          ref={popoverRef}
          className="dt24-popover"
          role="dialog"
          tabIndex={-1}
          aria-label={`${ariaLabelPrefix} - Chọn giờ (24 giờ)`}
          onKeyDown={handlePickerKey}
          onBlur={(event) => {
            const nextFocus = event.relatedTarget;
            if (nextFocus && nextFocus !== triggerRef.current && !event.currentTarget.contains(nextFocus)) {
              setPickerOpen(false);
            }
          }}
        >
          <div className="dt24-time-fields">
            {TIME_PARTS.map((part) => (
              <TimePartInput
                key={part.key}
                id={`${pickerId}-${part.key}`}
                label={part.label}
                max={part.max}
                digits={draft?.key === part.key ? draft.digits : time[part.key]}
                onChange={(event) => handlePartChange(part, event)}
                onBlur={() => finishPartEdit(part)}
                onStep={(step) => stepPart(part, step)}
                showStepButtons={part.key === 'hour'}
              />
            ))}
          </div>
          <div className="dt24-quick-minutes" role="group" aria-label="Chọn nhanh phút">
            {QUICK_MINUTES.map((option) => (
              <button
                key={option}
                type="button"
                aria-label={`${option} phút`}
                aria-pressed={option === minute}
                onClick={() => {
                  setDraft(null);
                  applyTime(pendingPart('hour', 23), option);
                }}
              >
                :{option}
              </button>
            ))}
          </div>
        </div>,
        document.body,
      )}
    </div>
  );
}
