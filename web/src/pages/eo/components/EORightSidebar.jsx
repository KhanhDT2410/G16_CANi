import { useMemo, useState } from 'react';
import { ArrowRight, Calendar, ChevronLeft, ChevronRight } from 'lucide-react';
import './EORightSidebar.css';

const toDateKey = (dateInput) => {
  if (!dateInput) return '';
  try {
    const d = new Date(dateInput);
    if (Number.isNaN(d.getTime())) return '';
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  } catch {
    return '';
  }
};

const formatDisplayDate = (key) => {
  if (!key) return '';
  const parts = key.split('-');
  return parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : key;
};

const formatEventTimeOnly = (evt) => {
  const s = evt?.startTime ? new Date(evt.startTime) : null;
  const e = evt?.endTime ? new Date(evt.endTime) : null;
  if (!s || Number.isNaN(s.getTime())) return '';
  const startStr = s.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
  if (e && !Number.isNaN(e.getTime())) {
    const endStr = e.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    return `${startStr} – ${endStr}`;
  }
  return startStr;
};

const WEEK_DAYS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

/**
 * EORightSidebar
 * Synchronized monthly activity calendar and selected-day event panel.
 */
export default function EORightSidebar({
  events = [],
  onOpenQr,
  onSelectEvent,
  onViewAllEvents,
}) {
  const activeEvents = useMemo(() => {
    return (events || [])
      .filter((e) => e && e.status !== 'CANCELLED')
      .sort(
        (a, b) =>
          new Date(a.startTime || a.eventDate || a.createdAt || 0) -
          new Date(b.startTime || b.eventDate || b.createdAt || 0)
      );
  }, [events]);

  const eventsByDate = useMemo(() => {
    const map = {};
    activeEvents.forEach((evt) => {
      const dateKeys = new Set();
      const baseKey = toDateKey(evt.startTime || evt.eventDate);
      if (baseKey) dateKeys.add(baseKey);
      (evt.shifts || []).forEach((sh) => {
        if (sh.status === 'CANCELLED') return;
        const shKey = toDateKey(sh.startTime);
        if (shKey) dateKeys.add(shKey);
      });
      dateKeys.forEach((k) => {
        if (!map[k]) map[k] = [];
        if (!map[k].some((item) => item.eventId === evt.eventId)) {
          map[k].push(evt);
        }
      });
    });
    return map;
  }, [activeEvents]);

  const todayKey = toDateKey(new Date());

  const [calendarViewDate, setCalendarViewDate] = useState(() => {
    const firstDate = activeEvents[0]?.startTime || activeEvents[0]?.eventDate;
    if (firstDate) {
      const d = new Date(firstDate);
      if (!Number.isNaN(d.getTime())) {
        return new Date(d.getFullYear(), d.getMonth(), 1);
      }
    }
    const now = new Date();
    return new Date(now.getFullYear(), now.getMonth(), 1);
  });

  const [selectedDateKey, setSelectedDateKey] = useState(() => {
    if (eventsByDate[todayKey]) return todayKey;
    const firstKey = Object.keys(eventsByDate).sort()[0];
    return firstKey || todayKey;
  });

  const year = calendarViewDate.getFullYear();
  const month = calendarViewDate.getMonth();
  const monthPrefix = `${year}-${String(month + 1).padStart(2, '0')}`;

  // Count distinct events scheduled inside the displayed month
  const monthEventCount = useMemo(() => {
    const uniqueIds = new Set();
    Object.entries(eventsByDate).forEach(([key, list]) => {
      if (key.startsWith(monthPrefix)) {
        list.forEach((evt) => uniqueIds.add(evt.eventId));
      }
    });
    return uniqueIds.size;
  }, [eventsByDate, monthPrefix]);

  const syncSelectedDateToMonth = (targetYear, targetMonth) => {
    const prefix = `${targetYear}-${String(targetMonth + 1).padStart(2, '0')}`;
    if (selectedDateKey.startsWith(prefix)) return;

    const firstEventInMonth = Object.keys(eventsByDate)
      .filter((k) => k.startsWith(prefix))
      .sort()[0];
    if (firstEventInMonth) {
      setSelectedDateKey(firstEventInMonth);
      return;
    }
    if (todayKey.startsWith(prefix)) {
      setSelectedDateKey(todayKey);
      return;
    }
    setSelectedDateKey(`${prefix}-01`);
  };

  const handlePrevMonth = () => {
    const next = new Date(year, month - 1, 1);
    setCalendarViewDate(next);
    syncSelectedDateToMonth(next.getFullYear(), next.getMonth());
  };

  const handleNextMonth = () => {
    const next = new Date(year, month + 1, 1);
    setCalendarViewDate(next);
    syncSelectedDateToMonth(next.getFullYear(), next.getMonth());
  };

  const handleToday = () => {
    const now = new Date();
    setCalendarViewDate(new Date(now.getFullYear(), now.getMonth(), 1));
    setSelectedDateKey(todayKey);
  };

  const handleSelectCell = (cell) => {
    if (!cell.dateKey) return;
    setSelectedDateKey(cell.dateKey);
    const [yStr, mStr] = cell.dateKey.split('-');
    const targetYear = Number(yStr);
    const targetMonth = Number(mStr) - 1;
    if (targetYear !== year || targetMonth !== month) {
      setCalendarViewDate(new Date(targetYear, targetMonth, 1));
    }
  };

  const calendarDays = useMemo(() => {
    const firstDay = new Date(year, month, 1);
    const startDayIndex = (firstDay.getDay() + 6) % 7;
    const daysInMonth = new Date(year, month + 1, 0).getDate();
    const daysInPrev = new Date(year, month, 0).getDate();

    const cells = [];
    for (let i = startDayIndex - 1; i >= 0; i--) {
      cells.push({
        dayNumber: daysInPrev - i,
        isCurrentMonth: false,
        dateKey: toDateKey(new Date(year, month - 1, daysInPrev - i)),
      });
    }
    for (let d = 1; d <= daysInMonth; d++) {
      cells.push({
        dayNumber: d,
        isCurrentMonth: true,
        dateKey: toDateKey(new Date(year, month, d)),
      });
    }
    const totalCells = cells.length > 35 ? 42 : 35;
    const remaining = totalCells - cells.length;
    for (let d = 1; d <= remaining; d++) {
      cells.push({
        dayNumber: d,
        isCurrentMonth: false,
        dateKey: toDateKey(new Date(year, month + 1, d)),
      });
    }
    return cells;
  }, [year, month]);

  const selectedDayEvents = eventsByDate[selectedDateKey] || [];
  const upcomingEvents = useMemo(() => activeEvents.slice(0, 3), [activeEvents]);

  const handleOpenEvent = (evt) => {
    if (onSelectEvent) {
      onSelectEvent(evt);
    } else if (onOpenQr) {
      onOpenQr(evt);
    } else if (onViewAllEvents) {
      onViewAllEvents();
    }
  };

  return (
    <aside className="eo-right-sidebar eo-widget-panel" aria-label="Lịch sự kiện">
      <div className="eo-cal-card">
        <div className="eo-cal-header">
          <div>
            <h3 className="eo-cal-title">
              <Calendar size={15} className="eo-cal-title-icon" aria-hidden="true" />
              <span>{month + 1}/{year}</span>
            </h3>
            <span className="eo-cal-sub">
              {monthEventCount} sự kiện
            </span>
          </div>

          <div className="eo-cal-nav">
            <button
              type="button"
              className="eo-cal-today-btn"
              onClick={handleToday}
              title="Về hôm nay"
            >
              Hôm nay
            </button>
            <button
              type="button"
              className="eo-cal-arrow-btn"
              onClick={handlePrevMonth}
              aria-label="Tháng trước"
            >
              <ChevronLeft size={14} />
            </button>
            <button
              type="button"
              className="eo-cal-arrow-btn"
              onClick={handleNextMonth}
              aria-label="Tháng sau"
            >
              <ChevronRight size={14} />
            </button>
          </div>
        </div>

        <div className="eo-cal-weekdays">
          {WEEK_DAYS.map((day, idx) => (
            <span
              key={day}
              className={`eo-cal-weekday ${idx >= 5 ? 'is-weekend' : ''}`}
            >
              {day}
            </span>
          ))}
        </div>

        <div className="eo-cal-grid">
          {calendarDays.map((cell) => {
            const count = (eventsByDate[cell.dateKey] || []).length;
            const isSelected = cell.dateKey === selectedDateKey;
            const isToday = cell.dateKey === todayKey;

            return (
              <button
                key={cell.dateKey}
                type="button"
                className={`eo-cal-day ${isSelected ? 'is-selected' : ''} ${
                  isToday ? 'is-today' : ''
                } ${!cell.isCurrentMonth ? 'is-outside' : ''} ${
                  count > 0 ? 'has-events' : ''
                }`}
                onClick={() => handleSelectCell(cell)}
                title={
                  count > 0
                    ? `${formatDisplayDate(cell.dateKey)}: ${count} sự kiện`
                    : formatDisplayDate(cell.dateKey)
                }
              >
                <span className="eo-cal-day-num">{cell.dayNumber}</span>
                <span className="eo-cal-day-dots" aria-hidden="true">
                  {count > 0 && <span className="eo-cal-dot" />}
                </span>
              </button>
            );
          })}
        </div>

        <div className="eo-cal-agenda">
          <div className="eo-cal-agenda-head">
            <span className="eo-cal-agenda-title">
              {selectedDayEvents.length > 0
                ? formatDisplayDate(selectedDateKey)
                : 'Sự kiện sắp tới'}
            </span>
            <span className="eo-cal-agenda-count">
              {selectedDayEvents.length > 0
                ? selectedDayEvents.length
                : upcomingEvents.length}
            </span>
          </div>

          {selectedDayEvents.length > 0 ? (
            <div className="eo-cal-list">
              {selectedDayEvents.map((evt) => {
                const timeRange = formatEventTimeOnly(evt);
                return (
                  <button
                    key={evt.eventId}
                    type="button"
                    className="eo-cal-item is-selected-day"
                    onClick={() => handleOpenEvent(evt)}
                  >
                    <div className="eo-cal-item-copy">
                      <span className="eo-cal-item-name">{evt.name || 'Sự kiện'}</span>
                      {timeRange && <span className="eo-cal-item-loc">{timeRange}</span>}
                    </div>
                    <ArrowRight size={14} className="eo-cal-item-arrow" aria-hidden="true" />
                  </button>
                );
              })}
            </div>
          ) : upcomingEvents.length > 0 ? (
            <div className="eo-cal-list">
              {upcomingEvents.map((evt) => {
                const rawDate = evt.startTime || evt.eventDate;
                const d = rawDate ? new Date(rawDate) : null;
                const valid = d && !Number.isNaN(d.getTime());
                const dayStr = valid ? String(d.getDate()).padStart(2, '0') : '--';
                const monthStr = valid ? `Thg ${d.getMonth() + 1}` : '---';
                const timeRange = formatEventTimeOnly(evt);

                return (
                  <button
                    key={evt.eventId}
                    type="button"
                    className="eo-cal-item"
                    onClick={() => handleOpenEvent(evt)}
                  >
                    <div className="eo-cal-date-chip">
                      <strong>{dayStr}</strong>
                      <span>{monthStr}</span>
                    </div>
                    <div className="eo-cal-item-copy">
                      <span className="eo-cal-item-name">{evt.name || 'Sự kiện'}</span>
                      {timeRange && <span className="eo-cal-item-loc">{timeRange}</span>}
                    </div>
                    <ArrowRight size={14} className="eo-cal-item-arrow" aria-hidden="true" />
                  </button>
                );
              })}
            </div>
          ) : (
            <div className="eo-cal-none">Chưa có sự kiện sắp tới.</div>
          )}
        </div>
      </div>
    </aside>
  );
}
