import { useSignedMediaUrl } from '../../../hooks/useSignedMediaUrl';
import PrivateMediaImage from '../../../components/common/PrivateMediaImage';

/**
 * Hiển thị một bong bóng tin nhắn trong hội thoại đối chất.
 * Hỗ trợ xem ảnh trực tiếp và liên kết tệp đính kèm.
 * Tuân thủ < 200 dòng theo AGENTS.md.
 */
const formatSenderRole = (role) => {
  if (!role) return '';
  const upper = String(role).toUpperCase();
  if (upper === 'EVENT_ORGANIZER' || upper === 'EO') return 'Ban tổ chức';
  if (upper === 'WORKER') return 'Nhân sự';
  if (upper === 'ADMIN') return 'Quản trị viên';
  if (upper === 'CUSTOMER_CARE' || upper === 'CC') return 'CSKH';
  if (upper === 'USER') return 'Người dùng';
  return role;
};

export const DisputeChatBubble = ({ message }) => {
  const isMe = message.isMe;
  const resolvedAttachmentUrl = useSignedMediaUrl(message.attachmentUrl);
  const isImage = message.attachmentUrl && (
    /\.(jpg|jpeg|png|webp|gif)/i.test(message.attachmentUrl) ||
    message.attachmentUrl.startsWith('data:image') ||
    message.attachmentUrl.startsWith('blob:')
  );

  return (
    <div className={`dispute-bubble-row ${isMe ? 'msg-outgoing' : 'msg-incoming'}`}>
      <div className="dispute-bubble-wrapper">
        {!isMe && (
          <div className="bubble-sender-meta">
            <span className="bubble-sender-name">{message.senderName || 'Người gửi'}</span>
            {message.senderRole && (
              <span className="bubble-sender-role">({formatSenderRole(message.senderRole)})</span>
            )}
          </div>
        )}
        <div className="dispute-bubble-content">
          <p className="bubble-text">{message.messageText}</p>
          {message.attachmentUrl && (
            <div className="bubble-attachment-box">
              {isImage ? (
                <PrivateMediaImage
                  src={message.attachmentUrl}
                  alt="Minh chứng"
                  className="bubble-attachment-thumb"
                  onClick={(url) => window.open(url, '_blank')}
                />
              ) : (
                <a href={resolvedAttachmentUrl || '#'} target="_blank" rel="noreferrer" className="bubble-attachment-link">
                  Tệp tài liệu đính kèm
                </a>
              )}
            </div>
          )}
        </div>
        <div className="bubble-time-stamp">
          {message.createdAt ? new Date(message.createdAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }) : ''}
        </div>
      </div>
    </div>
  );
};

export default DisputeChatBubble;
