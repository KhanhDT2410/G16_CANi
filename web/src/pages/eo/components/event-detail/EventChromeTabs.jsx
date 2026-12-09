import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Plus, X } from 'lucide-react';
import { getDynamicEventStatus } from '../../utils/eventHelpers';
import '../ShiftChromeTabs.css';

function formatEventDateShort(dateStr) {
  if (!dateStr) return '--/--';
  try {
    return new Date(dateStr).toLocaleDateString('vi-VN', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
    });
  } catch {
    return '--/--';
  }
}

/**
 * EventChromeTabs - Thanh chuyển đổi giữa các sự kiện theo kiểu Google Chrome Tab.
 * Hỗ trợ nút đóng tab (ẩn tạm thời khỏi thanh tab) và menu mở lại các tab đã ẩn.
 */
export default function EventChromeTabs({
  events = [],
  activeEventId,
  hiddenEventIds = [],
  onSelectEvent,
  onCloseTab,
  onRestoreEvent,
  onRestoreAll,
  accentColor = '#5B86E5',
}) {
  const trackRef = useRef(null);
  const restoreWrapRef = useRef(null);
  const [scrollState, setScrollState] = useState({ canLeft: false, canRight: false });
  const [restoreOpen, setRestoreOpen] = useState(false);

  const selectableEvents = useMemo(
    () => (Array.isArray(events) ? events : []).filter((e) => e && e.status !== 'CANCELLED'),
    [events]
  );

  const hiddenSet = useMemo(() => new Set(hiddenEventIds || []), [hiddenEventIds]);

  const visibleEvents = useMemo(
    () => selectableEvents.filter((ev) => ev.eventId === activeEventId || !hiddenSet.has(ev.eventId)),
    [selectableEvents, activeEventId, hiddenSet]
  );

  const hiddenEvents = useMemo(
    () => selectableEvents.filter((ev) => ev.eventId !== activeEventId && hiddenSet.has(ev.eventId)),
    [selectableEvents, activeEventId, hiddenSet]
  );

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
  }, [visibleEvents.length, updateScrollButtons]);

  useEffect(() => {
    const el = trackRef.current;
    if (!el || !activeEventId) return;
    const activeBtn = el.querySelector('[data-active-tab="true"]');
    if (activeBtn && typeof activeBtn.scrollIntoView === 'function') {
      activeBtn.scrollIntoView({ behavior: 'smooth', block: 'nearest', inline: 'nearest' });
    }
  }, [activeEventId]);

  useEffect(() => {
    if (!restoreOpen) return undefined;
    const handleOutside = (e) => {
      if (restoreWrapRef.current && !restoreWrapRef.current.contains(e.target)) {
        setRestoreOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, [restoreOpen]);

  if (selectableEvents.length === 0) return null;

  const canCloseAny = Boolean(onCloseTab) && visibleEvents.length > 1;
  const scrollTrackBy = (delta) => trackRef.current?.scrollBy({ left: delta, behavior: 'smooth' });

  return (
    <div className="shift-chrome-tabs-bar" style={{ '--chrome-tab-accent': accentColor }}>
      <div className="shift-chrome-tabs-scroll-group">
        {scrollState.canLeft && (
          <button
            type="button"
            className="shift-chrome-scroll-btn"
            onClick={() => scrollTrackBy(-240)}
            aria-label="Cuộn sang sự kiện trước"
            title="Cuộn sang trái"
          >
            <ChevronLeft size={15} strokeWidth={2.4} aria-hidden="true" />
          </button>
        )}

        <div
          ref={trackRef}
          className="shift-chrome-tabs-track"
          role="tablist"
          aria-label="Chuyển đổi giữa các sự kiện"
          onScroll={updateScrollButtons}
        >
          {visibleEvents.map((ev, idx) => {
            const isActive = ev.eventId === activeEventId;
            const dyn = getDynamicEventStatus(ev);
            const isDraft = ev.status === 'DRAFT';
            const confirmed = Number(ev.totalConfirmedWorkers || 0);
            const required = Number(ev.totalRequiredWorkers || 0);
            const dateLabel = formatEventDateShort(ev.startTime || ev.eventDate);

            const dotColor = isDraft
              ? '#94a3b8'
              : dyn.colorClass === 'green'
                ? '#10b981'
                : dyn.colorClass === 'red'
                  ? '#e11d48'
                  : dyn.colorClass === 'yellow'
                    ? '#f59e0b'
                    : '#5B86E5';

            const countTone = isDraft
              ? 'short'
              : required > 0 && confirmed >= required
                ? 'full'
                : required > 0 && confirmed === 0
                  ? 'emergency'
                  : 'short';

            return (
              <div
                key={ev.eventId || idx}
                role="tab"
                tabIndex={0}
                aria-selected={isActive}
                data-active-tab={isActive ? 'true' : 'false'}
                className={`shift-chrome-tab ${isActive ? 'is-active' : ''}`}
                onClick={() => onSelectEvent?.(ev)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    onSelectEvent?.(ev);
                  }
                }}
                title={`${ev.name} • ${dateLabel}${dyn?.label ? ` • ${dyn.label}` : ''}`}
              >
                <div className="shift-chrome-tab-top">
                  <span className="shift-chrome-status-dot" style={{ backgroundColor: dotColor }} />
                  <span className="shift-chrome-tab-title">{ev.name || `Sự kiện #${idx + 1}`}</span>
                  <span className={`shift-chrome-tab-count ${countTone}`}>
                    {isDraft ? 'Nháp' : `${confirmed}/${required}`}
                  </span>
                  {canCloseAny && (
                    <button
                      type="button"
                      className="event-chrome-tab-close"
                      aria-label={`Ẩn tab ${ev.name}`}
                      title="Đóng tab (ẩn khỏi thanh chuyển nhanh)"
                      onClick={(e) => {
                        e.stopPropagation();
                        onCloseTab(ev, visibleEvents);
                      }}
                    >
                      <X size={12} strokeWidth={2.5} aria-hidden="true" />
                    </button>
                  )}
                </div>
                <div className="shift-chrome-tab-meta">
                  <span>{dateLabel}</span>
                  {isDraft && <span className="shift-chrome-tab-tag-draft">· Bản nháp</span>}
                  {!isDraft && required > confirmed && (
                    <span className="shift-chrome-tab-tag-urgent">· Thiếu {required - confirmed}</span>
                  )}
                </div>
              </div>
            );
          })}
        </div>

        {scrollState.canRight && (
          <button
            type="button"
            className="shift-chrome-scroll-btn"
            onClick={() => scrollTrackBy(240)}
            aria-label="Cuộn sang sự kiện tiếp theo"
            title="Cuộn sang phải"
          >
            <ChevronRight size={15} strokeWidth={2.4} aria-hidden="true" />
          </button>
        )}
      </div>

      {hiddenEvents.length > 0 && (
        <div className="shift-chrome-tabs-right-slot" ref={restoreWrapRef}>
          <div className="event-chrome-restore-wrap">
            <button
              type="button"
              className="event-chrome-restore-btn"
              onClick={() => setRestoreOpen((prev) => !prev)}
              aria-expanded={restoreOpen}
              title="Mở lại các tab sự kiện đã đóng"
            >
              <Plus size={13} strokeWidth={2.4} aria-hidden="true" />
              <span>Mở lại ({hiddenEvents.length})</span>
            </button>

            {restoreOpen && (
              <div className="event-chrome-restore-menu" role="menu">
                <div className="event-chrome-restore-head">
                  <span>Tab sự kiện đã ẩn ({hiddenEvents.length})</span>
                  {onRestoreAll && (
                    <button
                      type="button"
                      className="event-chrome-restore-all"
                      onClick={() => {
                        onRestoreAll();
                        setRestoreOpen(false);
                      }}
                    >
                      Hiện tất cả
                    </button>
                  )}
                </div>
                {hiddenEvents.map((ev) => (
                  <button
                    key={ev.eventId}
                    type="button"
                    role="menuitem"
                    className="event-chrome-restore-item"
                    onClick={() => {
                      onRestoreEvent?.(ev);
                      setRestoreOpen(false);
                    }}
                  >
                    <span className="event-chrome-restore-name">{ev.name}</span>
                    <span className="event-chrome-restore-tag">
                      {formatEventDateShort(ev.startTime || ev.eventDate)}
                    </span>
                  </button>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
