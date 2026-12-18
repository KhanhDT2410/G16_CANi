import React, { useState, useEffect, useRef } from 'react';
import { directChatApi } from '../api/directChatApi';
import { QUICK_SHIFT_TEMPLATES } from '../types/directChat.constants';
import { showToast } from '../../../components/common/Toast';

/**
 * Khung hội thoại bên phải cho Split-View Tin nhắn nhân sự (EO Portal).
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DirectChatConversationPane = ({ activeChat, onOpenShiftDetail }) => {
  const [messages, setMessages] = useState([]);
  const [loadingInitial, setLoadingInitial] = useState(false);
  const [inputText, setInputText] = useState('');
  const [sending, setSending] = useState(false);
  const chatBodyRef = useRef(null);
  const isAtBottomRef = useRef(true);
  const prevMsgLengthRef = useRef(0);
  const convId = activeChat?.id;

  const scrollToBottom = (smooth = true) => {
    const el = chatBodyRef.current;
    if (!el) return;
    if (smooth) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    else el.scrollTop = el.scrollHeight;
  };

  useEffect(() => {
    if (!convId) {
      setMessages([]);
      return;
    }
    const seed = Array.isArray(activeChat?._initialMessages) ? activeChat._initialMessages : [];
    setMessages(seed);
    setLoadingInitial(!Array.isArray(activeChat?._initialMessages));
    prevMsgLengthRef.current = seed.length;
    isAtBottomRef.current = true;
  }, [convId]);

  useEffect(() => {
    let isMounted = true;
    if (!convId) return;

    let firstCycle = true;
    const fetchDetail = async () => {
      try {
        const res = await directChatApi.getConversationDetail(convId);
        if (!isMounted || !res?.messages) return;
        let hasChanged = false;
        setMessages((prev) => {
          const same =
            prev.length === res.messages.length &&
            prev[prev.length - 1]?.id === res.messages[res.messages.length - 1]?.id &&
            prev[prev.length - 1]?.messageText === res.messages[res.messages.length - 1]?.messageText;
          if (same) return prev;
          hasChanged = true;
          return res.messages;
        });
        setLoadingInitial(false);
        if (firstCycle || hasChanged) {
          firstCycle = false;
          window.dispatchEvent(new CustomEvent('cani_direct_chat_updated'));
        }
      } catch {
        if (isMounted) setLoadingInitial(false);
      }
    };

    const onVisible = () => {
      if (typeof document === 'undefined' || document.visibilityState === 'visible') fetchDetail();
    };
    fetchDetail();
    const interval = setInterval(onVisible, 3000);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      isMounted = false;
      clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [convId]);

  useEffect(() => {
    if (messages.length > prevMsgLengthRef.current) {
      if (isAtBottomRef.current || prevMsgLengthRef.current === 0) {
        scrollToBottom(prevMsgLengthRef.current > 0);
      }
      prevMsgLengthRef.current = messages.length;
    }
  }, [messages]);

  if (!activeChat) {
    return (
      <div className="direct-split-empty-pane">
        <div className="direct-split-empty-title">Chọn một cuộc trò chuyện</div>
        <div className="direct-split-empty-desc">
          Chọn nhân sự ở danh sách bên trái để xem lịch sử trao đổi và gửi tin nhắn trực tiếp.
        </div>
      </div>
    );
  }

  const handleSend = async (customText = null) => {
    const textToSend = (customText ?? inputText).trim();
    if (!textToSend || sending || !convId) return;

    const optimisticMsg = {
      id: `local-${Date.now()}`,
      senderId: 'me',
      senderName: 'Bạn',
      messageText: textToSend,
      isMe: true,
      createdAt: new Date().toISOString(),
    };

    setMessages((prev) => [...prev, optimisticMsg]);
    if (!customText) setInputText('');
    isAtBottomRef.current = true;
    setTimeout(() => scrollToBottom(true), 20);
    setSending(true);

    try {
      const saved = await directChatApi.sendMessage(convId, { messageText: textToSend });
      if (saved) {
        setMessages((prev) => prev.map((m) => (m.id === optimisticMsg.id ? saved : m)));
      }
      window.dispatchEvent(new CustomEvent('cani_direct_chat_updated'));
    } catch (err) {
      showToast(err?.message || 'Không thể gửi tin nhắn', 'error');
      setMessages((prev) => prev.filter((m) => m.id !== optimisticMsg.id));
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="direct-split-pane">
      <div className="direct-split-pane-header">
        <div className="direct-split-pane-user">
          <div className="direct-split-avatar">
            {activeChat.targetUserName ? activeChat.targetUserName.charAt(0).toUpperCase() : 'W'}
          </div>
          <div>
            <div className="direct-split-pane-name">{activeChat.targetUserName || 'Nhân sự CANi'}</div>
            <div className="direct-split-pane-meta">
              <span>SĐT: {activeChat.targetUserPhone || '—'}</span>
              {activeChat.type === 'SHIFT' && activeChat.shiftCode ? (
                <button
                  type="button"
                  className="direct-split-shift-link"
                  onClick={() => onOpenShiftDetail && onOpenShiftDetail(activeChat.shiftId)}
                >
                  Ca {activeChat.shiftCode} ↗
                </button>
              ) : (
                <span className="direct-split-context-pill">Trực tiếp 1-1</span>
              )}
            </div>
          </div>
        </div>
      </div>

      <div
        className="direct-split-pane-body"
        ref={chatBodyRef}
        onScroll={() => {
          const el = chatBodyRef.current;
          if (el) isAtBottomRef.current = el.scrollHeight - el.scrollTop - el.clientHeight <= 60;
        }}
      >
        {loadingInitial && messages.length === 0 ? (
          <div className="direct-split-hint">Đang tải nội dung trò chuyện...</div>
        ) : messages.length === 0 ? (
          <div className="direct-split-hint">Chưa có tin nhắn nào. Hãy bắt đầu cuộc trò chuyện với nhân sự.</div>
        ) : (
          messages.map((m) => (
            <div key={m.id} className={`dock-msg-item ${m.isMe ? 'me' : 'other'}`}>
              <div className="dock-msg-bubble">{m.messageText}</div>
              <div className="dock-msg-time">
                {m.createdAt
                  ? new Date(m.createdAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
                  : ''}
              </div>
            </div>
          ))
        )}
      </div>

      <div className="direct-split-quick-bar">
        {QUICK_SHIFT_TEMPLATES.map((tpl, idx) => (
          <button
            key={idx}
            type="button"
            className="dock-quick-chip"
            onClick={() => handleSend(tpl)}
            disabled={sending}
          >
            {tpl}
          </button>
        ))}
      </div>

      <form
        className="direct-split-composer"
        onSubmit={(e) => {
          e.preventDefault();
          handleSend();
        }}
      >
        <input
          type="text"
          className="dock-input"
          placeholder="Nhập tin nhắn trao đổi với nhân sự..."
          value={inputText}
          onChange={(e) => setInputText(e.target.value)}
          disabled={sending}
        />
        <button type="submit" className="direct-split-send-btn" disabled={!inputText.trim() || sending}>
          {sending ? 'Đang gửi...' : 'Gửi'}
        </button>
      </form>
    </div>
  );
};

export default DirectChatConversationPane;

