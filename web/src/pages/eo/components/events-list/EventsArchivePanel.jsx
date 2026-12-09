import { Archive, CalendarX2, Clock, MapPin, Trash2 } from 'lucide-react';
import StatusBadge from '../../../../components/common/StatusBadge';
import { formatEventTimeWindow } from './eventsListHelpers';

export default function EventsArchivePanel({
  cancelledEvents,
  cancelledShifts,
  onOpenEventDetail,
  onDeleteEvent,
}) {
  return (
    <section className="ev-surface-card ev-archive-panel">
      <div className="ev-archive-section">
        <div className="ev-archive-header">
          <div className="ev-archive-title-group">
            <span className="ev-archive-icon is-danger" aria-hidden="true">
              <CalendarX2 size={16} />
            </span>
            <div>
              <h3>Sự kiện đã hủy</h3>
              <p>Lưu trữ các sự kiện đã ngừng tuyển dụng hoặc đã hủy trước khi diễn ra.</p>
            </div>
          </div>
          <StatusBadge tone="danger" size="sm">
            {cancelledEvents.length} sự kiện
          </StatusBadge>
        </div>

        {cancelledEvents.length === 0 ? (
          <div className="ev-archive-empty">
            <Archive size={22} aria-hidden="true" />
            <span>Chưa có sự kiện nào bị hủy.</span>
          </div>
        ) : (
          <div className="ev-table-scroll">
            <table className="ev-table">
              <thead>
                <tr>
                  <th>Sự kiện</th>
                  <th>Địa điểm</th>
                  <th>Nhân sự</th>
                  <th>Trạng thái</th>
                  <th className="is-right">Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {cancelledEvents.map((evt) => (
                  <tr
                    key={evt.eventId}
                    className="ev-table-row"
                    onClick={() => onOpenEventDetail(evt)}
                  >
                    <td>
                      <div className="ev-cell-event">
                        <div className="ev-thumb-fallback is-muted">
                          {(evt.name || 'S').slice(0, 2).toUpperCase()}
                        </div>
                        <div className="ev-cell-event-meta">
                          <span className="ev-event-title">{evt.name}</span>
                          <span className="ev-event-time">
                            <Clock size={12} />
                            <span>{formatEventTimeWindow(evt)}</span>
                          </span>
                        </div>
                      </div>
                    </td>
                    <td>
                      <div className="ev-cell-venue">
                        <MapPin size={14} className="ev-venue-icon" />
                        <span className="ev-venue-text">{evt.venueAddress || '—'}</span>
                      </div>
                    </td>
                    <td>
                      <span className="ev-muted-num">
                        {evt.totalConfirmedWorkers || 0}/{evt.totalRequiredWorkers || 0} vị trí
                      </span>
                    </td>
                    <td>
                      <StatusBadge tone="danger" size="sm" dot>
                        Đã hủy
                      </StatusBadge>
                    </td>
                    <td className="is-right" onClick={(e) => e.stopPropagation()}>
                      <div className="ev-row-actions">
                        <button
                          type="button"
                          className="ev-row-btn"
                          onClick={() => onOpenEventDetail(evt)}
                        >
                          Xem chi tiết
                        </button>
                        {onDeleteEvent && (
                          <button
                            type="button"
                            className="ev-row-btn is-danger"
                            onClick={() => onDeleteEvent(evt.eventId)}
                            title="Xóa khỏi lịch sử"
                          >
                            <Trash2 size={14} />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {cancelledShifts.length > 0 && (
        <div className="ev-archive-section ev-archive-divider">
          <div className="ev-archive-header">
            <div className="ev-archive-title-group">
              <span className="ev-archive-icon is-warning" aria-hidden="true">
                <Clock size={16} />
              </span>
              <div>
                <h3>Ca làm việc đã hủy trong các sự kiện đang mở</h3>
                <p>Các ca lẻ đã hủy nhưng sự kiện chính vẫn đang hoạt động.</p>
              </div>
            </div>
            <StatusBadge tone="warning" size="sm">
              {cancelledShifts.length} ca
            </StatusBadge>
          </div>

          <div className="ev-cancelled-shifts-list">
            {cancelledShifts.map((sh) => (
              <div key={sh.shiftId} className="ev-cancelled-shift-item">
                <div className="ev-cancelled-shift-info">
                  <strong>{sh.title || 'Ca làm việc'}</strong>
                  <span>
                    Thuộc sự kiện: {sh.eventName} ·{' '}
                    {sh.startTime ? new Date(sh.startTime).toLocaleDateString('vi-VN') : '—'}
                  </span>
                </div>
                <button
                  type="button"
                  className="ev-row-btn"
                  onClick={() => onOpenEventDetail(sh.eventObj)}
                >
                  Xem sự kiện
                </button>
              </div>
            ))}
          </div>
        </div>
      )}
    </section>
  );
}
