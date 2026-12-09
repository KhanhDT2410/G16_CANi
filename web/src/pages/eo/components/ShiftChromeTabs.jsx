import React, { useRef, useState, useEffect, useCallback } from 'react';
import { getDynamicShiftStatus } from '../utils/eventHelpers';
import './ShiftChromeTabs.css';

function formatTabTime(timeStr) {
  if (!timeStr) return '--:--';
  try {
    return new Date(timeStr).toLocaleTimeString('vi-VN', {
      hour: '2-digit',
      minute: '2-digit',
    });
  } catch {
    return '--:--';
  }
}

/**
 * Thanh chuyển ca kiểu Google Chrome Tab:
 * - Không rớt dòng (cuộn ngang mượt + nút ‹ › khi tràn)
 * - Tab đang chọn nổi nền trắng nối liền trực tiếp xuống nội dung bên dưới
 * - Hiển thị nhanh trạng thái ca, khung giờ và tiến độ quân số confirmed/required
 */
export default function ShiftChromeTabs({
  shifts = [],
  activeShiftId,
  event = null,
  onSelectShift,
  onAddShift = null,
  accentColor = '#2563eb',
  rightSlot = null,
  ariaLabel = 'Chuyển đổi giữa các ca làm việc',
}) {
  const trackRef = useRef(null);
  const [scrollState, setScrollState] = useState({ canLeft: false, canRight: false });

  const updateScrollButtons = useCallback(() => {
    const el = trackRef.current;
    if (!el) return;
    const canLeft = el.scrollLeft > 4;
    const canRight = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setScrollState((prev) =>
      prev.canLeft === canLeft && prev.canRight === canRight ? prev : { canLeft, canRight }
    );
  }, []);

  useEffect(() => {
    updateScrollButtons();
    const el = trackRef.current;
    if (!el) return undefined;

    let observer;
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(updateScrollButtons);
      observer.observe(el);
    }
    window.addEventListener('resize', updateScrollButtons);
    return () => {
      if (observer) observer.disconnect();
      window.removeEventListener('resize', updateScrollButtons);
    };
  }, [shifts.length, updateScrollButtons]);

  useEffect(() => {
    const el = trackRef.current;
    if (!el || !activeShiftId) return;
    const activeBtn = el.querySelector('[data-active-tab="true"]');
    if (activeBtn && typeof activeBtn.scrollIntoView === 'function') {
      activeBtn.scrollIntoView({ behavior: 'smooth', block: 'nearest', inline: 'nearest' });
    }
  }, [activeShiftId]);

  if (!Array.isArray(shifts) || shifts.length === 0) {
    return null;
  }

  const scrollTrackBy = (delta) => {
    trackRef.current?.scrollBy({ left: delta, behavior: 'smooth' });
  };

  return (
    <div
      className="shift-chrome-tabs-bar"
      style={{ '--chrome-tab-accent': accentColor }}
    >
      <div className="shift-chrome-tabs-scroll-group">
        {scrollState.canLeft && (
          <button
            type="button"
            className="shift-chrome-scroll-btn"
            onClick={() => scrollTrackBy(-220)}
            aria-label="Cuộn sang ca trước"
            title="Cuộn sang trái"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <polyline points="15 18 9 12 15 6" />
            </svg>
          </button>
        )}

        <div
          ref={trackRef}
          className="shift-chrome-tabs-track"
          role="tablist"
          aria-label={ariaLabel}
          onScroll={updateScrollButtons}
        >
          {shifts.map((shift, idx) => {
            const isActive = shift.shiftId === activeShiftId;
            const confirmed = shift.confirmedWorkers || 0;
            const required = shift.requiredWorkers || 0;
            const missing = Math.max(0, required - confirmed);
            const isEmergency = Boolean(shift.emergency && missing > 0);
            const isDraft = shift.status === 'DRAFT' || event?.status === 'DRAFT';
            const dynStatus = getDynamicShiftStatus(shift, event?.status);
            const timeRange = `${formatTabTime(shift.startTime)}–${formatTabTime(shift.endTime)}`;

            const countTone = isEmergency
              ? 'emergency'
              : required > 0 && confirmed >= required
                ? 'full'
                : 'short';

            return (
              <button
                key={shift.shiftId || idx}
                type="button"
                role="tab"
                aria-selected={isActive}
                data-active-tab={isActive ? 'true' : 'false'}
                className={`shift-chrome-tab ${isActive ? 'is-active' : ''}`}
                onClick={() => onSelectShift?.(shift)}
                title={`${shift.jobType || 'Ca làm việc'} (${timeRange}) • ${confirmed}/${required} nhân sự${dynStatus?.label ? ` • ${dynStatus.label}` : ''}`}
              >
                <div className="shift-chrome-tab-top">
                  <span
                    className={`shift-chrome-status-dot ${isEmergency ? 'is-emergency' : ''}`}
                    style={{ backgroundColor: isEmergency ? '#e11d48' : dynStatus?.color || '#3b82f6' }}
                  />
                  <span className="shift-chrome-tab-title">
                    {shift.jobType || `Ca #${idx + 1}`}
                  </span>
                  <span className={`shift-chrome-tab-count ${countTone}`}>
                    {confirmed}/{required}
                  </span>
                </div>
                <div className="shift-chrome-tab-meta">
                  <span>{timeRange}</span>
                  {isEmergency && <span className="shift-chrome-tab-tag-urgent">· Khẩn cấp</span>}
                  {!isEmergency && isDraft && <span className="shift-chrome-tab-tag-draft">· Nháp</span>}
                </div>
              </button>
            );
          })}
        </div>

        {scrollState.canRight && (
          <button
            type="button"
            className="shift-chrome-scroll-btn"
            onClick={() => scrollTrackBy(220)}
            aria-label="Cuộn sang ca tiếp theo"
            title="Cuộn sang phải"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <polyline points="9 18 15 12 9 6" />
            </svg>
          </button>
        )}

        {onAddShift && (
          <button
            type="button"
            className="shift-chrome-add-btn"
            onClick={onAddShift}
            aria-label="Thêm ca làm việc mới"
            title="Thêm ca làm việc mới"
          >
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="5" x2="12" y2="19" />
              <line x1="5" y1="12" x2="19" y2="12" />
            </svg>
          </button>
        )}
      </div>

      {rightSlot && (
        <div className="shift-chrome-tabs-right-slot">
          {rightSlot}
        </div>
      )}
    </div>
  );
}
