import {
  NOTIFICATION_TYPE_CONFIG,
  formatRelativeTime,
  isChatNotification,
  isEmergencyNotification,
} from '../types/notification.constants';

/**
 * Hiển thị một dòng thông báo đơn lẻ trong danh sách (SRS UC-117 & Ticket EO-011)
 */
export const NotificationItem = ({ notification, onSelect }) => {
  const { title, body, type, isRead, createdAt } = notification;

  const isEmergency = isEmergencyNotification(notification);
  const isChat = !isEmergency && isChatNotification(notification);
  const typeConfig = isEmergency
    ? NOTIFICATION_TYPE_CONFIG.EMERGENCY
    : isChat
      ? NOTIFICATION_TYPE_CONFIG.CHAT_MESSAGE
      : NOTIFICATION_TYPE_CONFIG[type] || NOTIFICATION_TYPE_CONFIG.DEFAULT;
  const Icon = typeConfig.Icon;

  const handleClick = () => {
    if (onSelect) {
      onSelect(notification);
    }
  };

  return (
    <div
      className={`notif-item ${!isRead ? 'unread' : 'read'} ${isChat ? 'notif-item-chat' : ''}`}
      onClick={handleClick}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          handleClick();
        }
      }}
    >
      <div className={`notif-item-icon-box ${typeConfig.badgeClass}`} aria-hidden="true">
        <Icon size={17} strokeWidth={2} />
      </div>

      <div className="notif-item-content">
        <div className="notif-item-header">
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: '0.4rem' }}>
            <span className="notif-item-type-tag">{typeConfig.label}</span>
            {isChat && !isRead && (
              <span className="notif-item-chat-pill">Tin mới</span>
            )}
          </div>
          <span className="notif-item-time">{formatRelativeTime(createdAt)}</span>
        </div>

        <h4 className="notif-item-title">{title}</h4>
        {body && <p className="notif-item-body">{body}</p>}
      </div>

      {!isRead && <span className="notif-unread-dot" title="Chưa đọc" />}
    </div>
  );
};

export default NotificationItem;
