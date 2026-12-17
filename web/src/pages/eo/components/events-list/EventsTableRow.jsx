import { useState } from 'react';
import {
  AlertTriangle,
  Clock,
  Eye,
  Lock,
  MapPin,
  MoreVertical,
  Pencil,
  PlusCircle,
  Send,
  Trash2,
  XCircle,
} from 'lucide-react';
import StatusBadge from '../../../../components/common/StatusBadge';
import { getDynamicEventStatus, getEventUnderstaffedSummary } from '../../utils/eventHelpers';
import {
  formatEventTimeWindow,
  formatVndWhole,
  getShortEventCode,
  mapEventStatusTone,
  resolveEventEstimatedCost,
} from './eventsListHelpers';

export default function EventsTableRow({
  evt,
  isMenuOpen,
  openUpward,
  onToggleMenu,
  onCloseMenu,
  onOpenEventDetail,
  onOpenShiftWorkspace,
  onOpenAddShift,
  onOpenEditEvent,
  onOpenConfirmPublish,
  onCloseEvent,
  onCancelEvent,
  onDeleteEvent,
}) {
  const [imgFailed, setImgFailed] = useState(false);

  const dynStatus = getDynamicEventStatus(evt);
  const statusTone = mapEventStatusTone(dynStatus);
  const understaffed = getEventUnderstaffedSummary(evt);
  const singleShortShift = understaffed.count === 1 ? understaffed.alerts[0].shift : null;

  const required = Number(evt.totalRequiredWorkers || 0);
  const confirmed = Number(evt.totalConfirmedWorkers || 0);
  const fillPct = required > 0 ? Math.min(100, Math.round((confirmed / required) * 100)) : 0;

  const activeShiftsCount = (evt.shifts || []).filter((s) => s.status !== 'CANCELLED').length;
  const totalShiftsCount = activeShiftsCount > 0 ? activeShiftsCount : evt.totalShifts || 0;
  const estimatedCost = resolveEventEstimatedCost(evt);

  const rawStatus = String(evt.status || '').toUpperCase();
  const isInviteMode = String(evt.mode || '').toUpperCase() === 'INVITE';
  const isDraft = rawStatus === 'DRAFT';
  const isEnded = dynStatus.code === 'COMPLETED' || rawStatus === 'COMPLETED';
  const isCancelled = dynStatus.code === 'CANCELLED' || rawStatus === 'CANCELLED';
  const isEventMutable = !isEnded && !isCancelled;
  const isCancellable = isEventMutable;
  const canCloseEvent =
    Boolean(onCloseEvent) &&
    !isDraft &&
    rawStatus !== 'COMPLETED' &&
    rawStatus !== 'CANCELLED' &&
    rawStatus !== 'SUSPENDED';

  let barTone = 'is-primary';
  if (required > 0 && confirmed >= required) {
    barTone = 'is-success';
  } else if (understaffed.count > 0) {
    barTone = 'is-danger';
  }

  return (
    <tr
      className={`ev-table-row ${understaffed.count > 0 ? 'is-understaffed' : ''}`}
      onClick={() => onOpenEventDetail(evt)}
    >
      <td>
        <div className="ev-cell-event">
          {evt.imageUrl && !imgFailed ? (
            <img
              src={evt.imageUrl}
              alt={evt.name || 'Ảnh sự kiện'}
              className="ev-row-thumb"
              onError={() => setImgFailed(true)}
            />
          ) : (
            <div className="ev-thumb-fallback" aria-hidden="true">
              {(evt.name || 'CN').slice(0, 2).toUpperCase()}
            </div>
          )}

          <div className="ev-cell-event-meta">
            <div className="ev-event-title-row">
              <span className="ev-event-title" title={evt.name}>
                {evt.name}
              </span>
              {isInviteMode && (
                <span className="ev-mode-tag" title="Chế độ mời trực tiếp">
                  Mời trực tiếp
                </span>
              )}
            </div>
            <div className="ev-event-sub-row">
              <span className="ev-event-time">
                <Clock size={12} aria-hidden="true" />
                <span>{formatEventTimeWindow(evt)}</span>
              </span>
              <span className="ev-event-code">#{getShortEventCode(evt.eventId)}</span>
            </div>
          </div>
        </div>
      </td>

      <td>
        <div className="ev-cell-venue" title={evt.venueAddress || 'Chưa cập nhật địa điểm'}>
          <MapPin size={14} className="ev-venue-icon" aria-hidden="true" />
          <span className="ev-venue-text">{evt.venueAddress || 'Chưa cập nhật địa điểm'}</span>
        </div>
      </td>

      <td>
        <div className="ev-workforce-cell">
          <div className="ev-workforce-top">
            <span className="ev-workforce-fraction">
              <strong>{confirmed}</strong>/{required} nhân sự
            </span>
            <span className="ev-workforce-pct">{fillPct}%</span>
          </div>
          <div className="ev-progress-track" aria-hidden="true">
            <div className={`ev-progress-fill ${barTone}`} style={{ width: `${fillPct}%` }} />
          </div>
          <div className="ev-workforce-bottom">
            <span className="ev-shift-count">{totalShiftsCount} ca làm</span>
            {understaffed.count > 0 && (
              <button
                type="button"
                className="ev-understaffed-pill"
                onClick={(event) => {
                  event.stopPropagation();
                  if (singleShortShift?.shiftId && onOpenShiftWorkspace) onOpenShiftWorkspace(singleShortShift, evt);
                  else onOpenEventDetail(evt);
                }}
              >
                <AlertTriangle size={11} aria-hidden="true" />
                <span>Thiếu người sát giờ ({understaffed.count} ca)</span>
              </button>
            )}
          </div>
        </div>
      </td>

      <td>
        <div className="ev-budget-cell">
          <span className="ev-budget-value">{formatVndWhole(estimatedCost, '0 đ')}</span>
          <span className="ev-budget-sub">Thù lao dự kiến</span>
        </div>
      </td>

      <td>
        <div className="ev-status-cell">
          <StatusBadge
            tone={statusTone}
            size="sm"
            dot={dynStatus.code === 'IN_PROGRESS' || dynStatus.code === 'RECRUITING'}
          >
            {dynStatus.label}
          </StatusBadge>

          {isDraft && (
            <div className="ev-draft-actions" onClick={(e) => e.stopPropagation()}>
              {dynStatus.isExpiredDraft ? (
                <button
                  type="button"
                  className="ev-draft-link is-warn"
                  onClick={() => onOpenEditEvent(evt)}
                >
                  Sửa lịch tổ chức
                </button>
              ) : (
                <button
                  type="button"
                  className="ev-draft-link is-primary"
                  onClick={() => onOpenConfirmPublish(evt)}
                >
                  Đăng tuyển ngay
                </button>
              )}
              <button
                type="button"
                className="ev-draft-link"
                onClick={() => onOpenAddShift(evt.eventId)}
              >
                + Thêm ca
              </button>
            </div>
          )}
        </div>
      </td>

      <td className="is-right" onClick={(e) => e.stopPropagation()}>
        <div className="ev-row-actions">
          <button
            type="button"
            className="ev-row-btn"
            onClick={() => onOpenEventDetail(evt)}
          >
            <Eye size={14} />
            <span>Chi tiết</span>
          </button>

          <div className="ev-kebab-wrap">
            <button
              type="button"
              className="ev-kebab-btn"
              aria-label={`Thao tác khác cho ${evt.name}`}
              aria-expanded={isMenuOpen}
              onClick={onToggleMenu}
            >
              <MoreVertical size={16} />
            </button>

            {isMenuOpen && (
              <div className={`ev-kebab-menu ${openUpward ? 'is-upward' : ''}`} role="menu">
                <button
                  type="button"
                  className="ev-kebab-item"
                  role="menuitem"
                  onClick={() => {
                    onCloseMenu();
                    onOpenEventDetail(evt);
                  }}
                >
                  <Eye size={14} />
                  <span>Xem chi tiết & ca làm</span>
                </button>

                {isEventMutable && (
                  <button
                    type="button"
                    className="ev-kebab-item"
                    role="menuitem"
                    onClick={() => {
                      onCloseMenu();
                      onOpenAddShift(evt.eventId);
                    }}
                  >
                    <PlusCircle size={14} />
                    <span>Thêm ca làm việc</span>
                  </button>
                )}

                {isEventMutable && (
                  <button
                    type="button"
                    className="ev-kebab-item"
                    role="menuitem"
                    onClick={() => {
                      onCloseMenu();
                      onOpenEditEvent(evt);
                    }}
                  >
                    <Pencil size={14} />
                    <span>Chỉnh sửa sự kiện</span>
                  </button>
                )}

                {isDraft && !dynStatus.isExpiredDraft && (
                  <button
                    type="button"
                    className="ev-kebab-item is-primary"
                    role="menuitem"
                    onClick={() => {
                      onCloseMenu();
                      onOpenConfirmPublish(evt);
                    }}
                  >
                    <Send size={14} />
                    <span>Xác nhận & Đăng tuyển</span>
                  </button>
                )}

                {canCloseEvent && (
                  <button
                    type="button"
                    className="ev-kebab-item"
                    role="menuitem"
                    onClick={() => {
                      onCloseMenu();
                      onCloseEvent(evt);
                    }}
                  >
                    <Lock size={14} />
                    <span>Đóng sự kiện</span>
                  </button>
                )}

                {isCancellable && (
                  <button
                    type="button"
                    className="ev-kebab-item is-danger"
                    role="menuitem"
                    onClick={() => {
                      onCloseMenu();
                      if (isDraft) {
                        onDeleteEvent(evt);
                      } else {
                        onCancelEvent(evt);
                      }
                    }}
                  >
                    {isDraft ? <Trash2 size={14} /> : <XCircle size={14} />}
                    <span>{isDraft ? 'Xóa bản nháp' : 'Hủy sự kiện'}</span>
                  </button>
                )}
              </div>
            )}
          </div>
        </div>
      </td>
    </tr>
  );
}
