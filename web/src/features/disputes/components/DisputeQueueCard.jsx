import { useState } from 'react';
import { DISPUTE_STATUS_CONFIG, DISPUTE_TYPE_LABELS, hasDisputeUnread } from '../types/dispute.constants';

/**
 * Thẻ hiển thị một tranh chấp trong hàng đợi sidebar.
 * Mặc định thu gọn (mã, tên, thời hạn), bấm xổ xuống để xem đầy đủ thông tin.
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DisputeQueueCard = ({ item, isSelected, onSelect, isArbitrator = true }) => {
  const [isExpanded, setIsExpanded] = useState(false);

  const hasUnread = hasDisputeUnread(item, isArbitrator);
  const statusCfg = DISPUTE_STATUS_CONFIG[item.status] || {
    label: item.status,
    badgeClass: 'badge-status-open',
  };
  const typeLabel = DISPUTE_TYPE_LABELS[item.type] || item.type;
  const slaText = item.slaDeadline
    ? new Date(item.slaDeadline).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' })
    : 'Chưa xác định';
  const isOverdue = Boolean(item.slaDeadline && new Date(item.slaDeadline).getTime() < Date.now());
  const cardTime = item.lastMessageAt || item.createdAt;
  const msgTime = cardTime
    ? new Date(cardTime).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
    : null;

  const handleToggleExpand = (e) => {
    e.stopPropagation();
    setIsExpanded((prev) => !prev);
  };

  return (
    <div
      className={`queue-item-card ${isSelected ? 'selected' : ''} ${hasUnread ? 'has-unread' : ''} ${isExpanded ? 'is-expanded' : 'is-compact'}`}
      onClick={() => onSelect(item.id)}
      role="button"
      tabIndex={0}
    >
      {/* Dòng tóm tắt: Mã đơn + Chấm unread + Thời hạn + Nút xổ xuống */}
      <div className="item-card-top">
        <div className="item-card-top-left">
          <span className="item-card-id">{item.displayId || `#${item.id?.substring(0, 8)}`}</span>
          {hasUnread && <span className="item-card-dot-badge" title="Có tin nhắn mới chưa đọc" />}
        </div>
        <div className="item-card-top-right">
          {!isExpanded && (
            item.resolvedAt ? (
              <span className="item-card-sla-compact resolved">
                Đã xử lý: {new Date(item.resolvedAt).toLocaleDateString('vi-VN')}
              </span>
            ) : (
              <span className={`item-card-sla-compact ${item.slaAtRisk || isOverdue ? 'at-risk' : ''}`}>
                {isOverdue ? `Quá hạn: ${slaText}` : `Hạn: ${slaText}`}
              </span>
            )
          )}
          <button
            type="button"
            className={`item-card-expand-btn ${isExpanded ? 'expanded' : ''}`}
            onClick={handleToggleExpand}
            aria-expanded={isExpanded}
            aria-label={isExpanded ? 'Thu gọn thông tin tranh chấp' : 'Mở rộng thông tin tranh chấp'}
            title={isExpanded ? 'Thu gọn' : 'Xem đầy đủ'}
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
              <polyline points="6 9 12 15 18 9" />
            </svg>
          </button>
        </div>
      </div>

      {/* Tên dispute (thu gọn 1 dòng khi đóng, đầy đủ khi mở) */}
      <h4 className={`item-card-title ${!isExpanded ? 'compact' : ''}`} title={item.title}>
        {item.title}
      </h4>

      {/* Phần thông tin đầy đủ khi bấm xổ xuống */}
      {isExpanded && (
        <div className="item-card-expanded-details">
          <div className="item-card-status-row">
            <span className={`dispute-badge ${statusCfg.badgeClass}`}>{statusCfg.label}</span>
            {msgTime && <span className="item-card-msg-time">{msgTime}</span>}
          </div>

          {hasUnread && (
            <div className="item-card-unread-row">
              {isArbitrator && item.workerUnreadCount > 0 && (
                <span className="unread-sender-pill worker" title={`Nhân sự ${item.workerName || ''} đã gửi tin nhắn`}>
                  Nhân sự: {item.workerName ? item.workerName : 'Nhân sự'} ({item.workerUnreadCount} tin mới)
                </span>
              )}
              {isArbitrator && item.eoUnreadCount > 0 && (
                <span className="unread-sender-pill eo" title={`Ban tổ chức ${item.eoName || ''} đã gửi tin nhắn`}>
                  Ban tổ chức: {item.eoName ? item.eoName : 'Ban tổ chức'} ({item.eoUnreadCount} tin mới)
                </span>
              )}
              {(!isArbitrator || (!item.workerUnreadCount && !item.eoUnreadCount)) && item.unreadCount > 0 && (
                <span className="unread-sender-pill default">
                  {isArbitrator && item.lastMessageSenderName ? `${item.lastMessageSenderName}: ` : ''}{item.unreadCount} tin mới
                </span>
              )}
            </div>
          )}

          <div className="item-card-bottom">
            <span className="item-card-type">
              {typeLabel.includes(' / ') ? (
                <>
                  {typeLabel.split(' / ')[0]}
                  <br />
                  / {typeLabel.split(' / ').slice(1).join(' / ')}
                </>
              ) : (
                typeLabel
              )}
            </span>
            {item.resolvedAt ? (
              <span className="item-card-sla resolved">
                Đã xử lý: {new Date(item.resolvedAt).toLocaleDateString('vi-VN')}
              </span>
            ) : (
              <span className={`item-card-sla ${item.slaAtRisk || isOverdue ? 'at-risk' : ''}`}>
                {isOverdue ? (
                  <>
                    Đã quá hạn:
                    <br />
                    {slaText}
                  </>
                ) : (
                  <>
                    Thời hạn xử lý:
                    <br />
                    {slaText}
                  </>
                )}
              </span>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default DisputeQueueCard;
