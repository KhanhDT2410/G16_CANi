import { useState, useEffect, useRef, useCallback } from 'react';
import { useSupportChat } from '../../../features/support-tickets';
import PrivateMediaImage from '../../../components/common/PrivateMediaImage';
import SignedMediaLink from '../../../components/common/SignedMediaLink';
import { isImageUrl } from '../../../features/support-tickets/utils/resolveAssetUrl';
import './EOSupportChatPanel.css';

const EO_QUICK_PROMPTS = [
  'Cần hỗ trợ kiểm tra tiền công của ca',
  'Cần điều động nhân sự thay thế khẩn cấp',
  'Lỗi quét mã QR điểm danh tại sự kiện',
  'Yêu cầu gặp trực tiếp chuyên viên CSKH',
];

/**
 * Khung Hội Thoại Trực Tuyến CSKH CANi 24/7 dành cho Event Organizer.
 * Dùng chung state & polling từ SupportChatProvider để đồng bộ tuyệt đối với bong bóng nổi.
 */
export default function EOSupportChatPanel() {
  const {
    messages,
    loading,
    sending,
    convStatus,
    activeShiftContext,
    pendingAttachment,
    isUploading,
    isPoppedOutInChatTab,
    popOutToFloating,
    dockBackToInline,
    sendMessage,
    uploadAttachment,
    clearPendingAttachment,
    clearActiveShiftContext,
    refreshConversation,
  } = useSupportChat();

  const [inputText, setInputText] = useState('');
  const scrollContainerRef = useRef(null);
  const fileInputRef = useRef(null);
  const isAtBottomRef = useRef(true);
  const prevMsgLengthRef = useRef(messages.length);

  const scrollToBottom = useCallback((behavior = 'smooth') => {
    const el = scrollContainerRef.current;
    if (!el) return;
    if (behavior === 'auto') {
      el.scrollTop = el.scrollHeight;
    } else {
      el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    }
  }, []);

  const handleScroll = () => {
    const el = scrollContainerRef.current;
    if (!el) return;
    isAtBottomRef.current = el.scrollHeight - el.scrollTop - el.clientHeight <= 80;
  };

  useEffect(() => {
    if (isPoppedOutInChatTab) return;
    if (messages.length > prevMsgLengthRef.current && isAtBottomRef.current) {
      scrollToBottom('smooth');
    }
    prevMsgLengthRef.current = messages.length;
  }, [messages, isPoppedOutInChatTab, scrollToBottom]);

  useEffect(() => {
    if (!loading && !isPoppedOutInChatTab && messages.length > 0) {
      scrollToBottom('auto');
    }
  }, [loading, isPoppedOutInChatTab, messages.length, scrollToBottom]);

  const handleSendMessage = async (textToSend) => {
    const text = (textToSend || inputText).trim();
    if ((!text && !pendingAttachment) || sending || isUploading) return;
    if (!textToSend) setInputText('');
    isAtBottomRef.current = true;
    await sendMessage(text);
    scrollToBottom('smooth');
  };

  const handleFileSelect = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    await uploadAttachment(file);
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSendMessage();
    }
  };

  if (isPoppedOutInChatTab) {
    return (
      <div className="eo-chat-panel-container eo-chat-popped-state animate-fade-in-up">
        <div className="eo-chat-popped-card">
          <div className="eo-chat-avatar-badge" style={{ margin: '0 auto 1rem' }}>CSKH</div>
          <h4>Hội thoại đang mở ở cửa sổ nổi</h4>
          <p>
            Bạn có thể tự do chuyển sang tab Sự kiện hoặc Ca làm việc khác để vừa duyệt ca vừa trao đổi cùng CSKH CANi.
          </p>
          <button type="button" className="eo-chat-send-btn" onClick={dockBackToInline}>
            Thu về khung lớn tại đây
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="eo-chat-panel-container animate-fade-in-up">
      <div className="eo-chat-panel-header">
        <div className="eo-chat-header-info">
          <div className="eo-chat-avatar-badge">
            CSKH
            <span className="eo-chat-online-dot" />
          </div>
          <div className="eo-chat-header-text">
            <h4>Đội Ngũ Hỗ Trợ Khách Hàng CANi 24/7</h4>
            <p>
              <span
                className="eo-chat-status-pill"
                style={convStatus === 'CLOSED' ? { background: '#94a3b8' } : undefined}
              />
              {convStatus === 'CLOSED'
                ? 'Phiên hỗ trợ đã đóng'
                : convStatus === 'ESCALATED'
                ? 'Đã chuyển cấp xử lý'
                : 'Đang trực tuyến • Phản hồi trung bình < 5 phút'}
            </p>
          </div>
        </div>

        <div className="eo-chat-header-actions">
          <button type="button" className="eo-chat-action-btn" onClick={popOutToFloating} title="Mở chat dạng bong bóng nổi để vừa chat vừa duyệt ca">
            Mở cửa sổ nổi
          </button>
          <button type="button" className="eo-chat-action-btn" onClick={refreshConversation} title="Tải lại tin nhắn">
            Làm mới
          </button>
        </div>
      </div>

      <div className="eo-chat-messages-scroll" ref={scrollContainerRef} onScroll={handleScroll}>
        <div className="eo-chat-date-divider">
          <span>Hôm nay</span>
        </div>

        {loading && messages.length <= 1 ? (
          <div className="eo-chat-loading-state">Đang tải dữ liệu hội thoại...</div>
        ) : (
          messages.map((msg) => (
            <div key={msg.id} className={`eo-chat-row ${msg.isBot ? 'staff' : 'user'}`}>
              <div className="eo-chat-bubble-wrap">
                <span className="eo-chat-sender-name">{msg.senderName || (msg.isBot ? 'CSKH CANi' : 'Tôi (Ban Tổ Chức)')}</span>
                <div className="eo-chat-bubble">
                  {msg.shiftCode && (
                    <div className="eo-chat-shift-tag">
                      Ca: {msg.shiftCode} {msg.shiftName ? `• ${msg.shiftName}` : ''}
                    </div>
                  )}
                  <div>{msg.text}</div>
                  {msg.attachmentUrl && (
                    <div className="eo-chat-attachment-wrap">
                      {isImageUrl(msg.attachmentUrl) ? (
                        <SignedMediaLink href={msg.attachmentUrl} target="_blank" rel="noopener noreferrer">
                          <PrivateMediaImage src={msg.attachmentUrl} alt="Đính kèm" className="eo-chat-attachment-thumb" />
                        </SignedMediaLink>
                      ) : (
                        <SignedMediaLink href={msg.attachmentUrl} target="_blank" rel="noopener noreferrer" className="eo-chat-attachment-doc">
                          Xem tệp đính kèm ↗
                        </SignedMediaLink>
                      )}
                    </div>
                  )}
                </div>
                <span className="eo-chat-msg-time">{msg.time}</span>
              </div>
            </div>
          ))
        )}
      </div>

      {convStatus === 'CLOSED' && (
        <div className="eo-chat-status-banner">
          Cuộc trò chuyện này đã được đóng. Gửi tin nhắn mới bên dưới nếu bạn cần mở lại yêu cầu hỗ trợ.
        </div>
      )}

      {activeShiftContext && (
        <div className="eo-chat-context-banner">
          <span>Đang trao đổi về ca: <strong>{activeShiftContext.shiftCode || activeShiftContext.shiftName || 'Ca làm việc'}</strong></span>
          <button type="button" onClick={clearActiveShiftContext} title="Hủy gắn ca làm">✕</button>
        </div>
      )}

      {pendingAttachment && (
        <div className="eo-chat-context-banner">
          <span>Đính kèm: <strong>{pendingAttachment.name}</strong></span>
          <button type="button" onClick={clearPendingAttachment} title="Hủy tệp này">✕</button>
        </div>
      )}

      <div className="eo-chat-quick-prompts">
        {EO_QUICK_PROMPTS.map((prompt) => (
          <button key={prompt} type="button" className="eo-chat-prompt-chip" onClick={() => handleSendMessage(prompt)} disabled={sending}>
            {prompt}
          </button>
        ))}
      </div>

      <div className="eo-chat-input-bar">
        <input
          type="file"
          ref={fileInputRef}
          style={{ display: 'none' }}
          accept="image/*,.pdf,.doc,.docx,.txt"
          onChange={handleFileSelect}
        />
        <button
          type="button"
          className="eo-chat-action-btn"
          onClick={() => fileInputRef.current?.click()}
          disabled={sending || isUploading}
          title="Đính kèm tệp hoặc hình ảnh"
        >
          Đính kèm
        </button>
        <input
          type="text"
          className="eo-chat-input-field"
          placeholder={isUploading ? 'Đang tải tệp lên...' : 'Nhập nội dung cần hỗ trợ với CSKH (nhấn Enter để gửi)...'}
          value={inputText}
          onChange={(e) => setInputText(e.target.value)}
          onKeyDown={handleKeyDown}
          disabled={sending || isUploading}
        />
        <button
          type="button"
          className="eo-chat-send-btn"
          onClick={() => handleSendMessage()}
          disabled={sending || isUploading || (!inputText.trim() && !pendingAttachment)}
        >
          {sending ? 'Đang gửi...' : 'Gửi tin nhắn'}
        </button>
      </div>
    </div>
  );
}
