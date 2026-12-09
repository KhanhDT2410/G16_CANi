import React, { useMemo } from 'react';
import { Clock } from 'lucide-react';

/**
 * ShiftTimelineBar - Thanh trực quan hóa vị trí các ca làm trên trục thời gian sự kiện.
 */
export default function ShiftTimelineBar({
  eventStart,
  eventEnd,
  shifts = [],
  editingIndex = null,
  onSelectShift,
}) {
  const timeline = useMemo(() => {
    const eStart = new Date(eventStart).getTime();
    const eEnd = new Date(eventEnd).getTime();
    if (!Number.isFinite(eStart) || !Number.isFinite(eEnd) || eEnd <= eStart || shifts.length === 0) {
      return null;
    }
    const span = eEnd - eStart;
    const blocks = shifts.map((sh, idx) => {
      const s = Math.max(eStart, new Date(sh.startTime).getTime());
      const e = Math.min(eEnd, new Date(sh.endTime).getTime());
      const leftPct = Math.max(0, Math.min(98, ((s - eStart) / span) * 100));
      const rawWidth = ((Math.max(s, e) - s) / span) * 100;
      const widthPct = Math.max(6, Math.min(100 - leftPct, rawWidth));
      return {
        idx,
        jobType: sh.jobType,
        workers: sh.requiredWorkers || 1,
        leftPct,
        widthPct,
        timeText: `${new Date(sh.startTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}–${new Date(sh.endTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`,
      };
    });
    return {
      startLabel: new Date(eStart).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      endLabel: new Date(eEnd).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      blocks,
    };
  }, [eventStart, eventEnd, shifts]);

  if (!timeline) return null;

  return (
    <div className="ecw-timeline-card">
      <div className="ecw-timeline-head">
        <span className="ecw-timeline-title">
          <Clock size={14} aria-hidden="true" />
          <span>Trục thời gian phân bổ ca ({shifts.length} ca)</span>
        </span>
        <span className="ecw-timeline-bounds">
          {timeline.startLabel} → {timeline.endLabel}
        </span>
      </div>

      <div className="ecw-timeline-lanes">
        {timeline.blocks.map((blk) => (
          <div className="ecw-timeline-track" key={blk.idx}>
            <button
              type="button"
              onClick={() => onSelectShift?.(blk.idx)}
              className={`ecw-timeline-block ${editingIndex === blk.idx ? 'is-editing' : ''}`}
              style={{ left: `${blk.leftPct}%`, width: `${blk.widthPct}%` }}
              title={`Ca #${blk.idx + 1}: ${blk.jobType} (${blk.timeText})`}
            >
              <span className="ecw-timeline-block-name">
                #{blk.idx + 1} {blk.jobType}
              </span>
              <span className="ecw-timeline-block-time">{blk.timeText}</span>
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
