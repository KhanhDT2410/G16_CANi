import React, { useState, useEffect, useRef } from 'react';
import { createPortal } from 'react-dom';
import { directChatApi } from '../api/directChatApi';
import { QUICK_SHIFT_TEMPLATES } from '../types/directChat.constants';
import { showToast } from '../../../components/common/Toast';
import './DirectChat.css';

/**
 * Cửa sổ Pop-up Messenger Dock nổi ở góc màn hình dành cho EO chat với Worker.
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DirectMessengerDock = ({ activeChat, onClose, onOpenShiftDetail }) => {
  const [messages, setMessages] = useState([]);
  const [loadingInitial, setLoadingInitial] = useState(false);
  const [inputText, setInputText] = useState('');
  const [isMinimized, setIsMinimized] = useState(false);
  const [sending, setSending] = useState(false);
  const chatBodyRef = useRef(null);
  const isAtBottomRef = useRef(true);
  const prevMsgLengthRef = useRef(0);
  const initialMessagesRef = useRef(activeChat?._initialMessages);
  initialMessagesRef.current = activeChat?._initialMessages;

  const convId = activeChat?.id;

  const scrollToBottom = (smooth = true) => {
    const el = chatBodyRef.current;
    if (!el) return;
    if (smooth) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
    else el.scrollTop = el.scrollHeight;
  };

  const handleScroll = () => {
    const el = chatBodyRef.current;
    if (el) isAtBottomRef.current = el.scrollHeight - el.scrollTop - el.clientHeight <= 60;
  };

  // Reset state ngay khi chuyển hội thoại hoặc mở lại cùng một hội thoại
  useEffect(() => {
    if (!convId) return;
    const seed = Array.isArray(initialMessagesRef.current) ? initialMessagesRef.current : [];
    setMessages(seed);
    setLoadingInitial(!Array.isArray(initialMessagesRef.current));
    prevMsgLengthRef.current = seed.length;
    isAtBottomRef.current = true;
  }, [convId]);

  useEffect(() => {
    if (activeChat) setIsMinimized(false);
  }, [activeChat]);

  // Lấy tin nhắn và Polling cập nhật mỗi 3s (tạm dừng khi thu nhỏ để không đánh dấu đã đọc nhầm)
  useEffect(() => {
    let isMounted = true;
    if (!convId || isMinimized) return;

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
  }, [convId, isMinimized]);

  useEffect(() => {
    if (!isMinimized && messages.length > prevMsgLengthRef.current) {
      if (isAtBottomRef.current || prevMsgLengthRef.current === 0) {
        scrollToBottom(prevMsgLengthRef.current > 0);
      }
      prevMsgLengthRef.current = messages.length;
    }
  }, [messages, isMinimized]);

  useEffect(() => {
    if (!isMinimized && convId) {
      isAtBottomRef.current = true;
      setTimeout(() => scrollToBottom(false), 50);
    }
  }, [isMinimized, convId]);

  if (!activeChat) return null;

  const handleSend = async (customText = null) => {
    const textToSend = (customText || inputText).trim();
    if (!textToSend || sending || !convId) return;

    const optimisticMsg = {
      id: `local-${Date.now()}`,
      senderId: 'me',
      senderName: 'Bạn',
      messageText: textToSend,
      createdAt: new Date().toISOString(),
      isMe: true,
    };

    setMessages((prev) => [...prev, optimisticMsg]);
    if (!customText) setInputText('');
    setSending(true);
    isAtBottomRef.current = true;
    setTimeout(() => scrollToBottom(true), 50);

    try {
      const saved = await directChatApi.sendMessage(convId, { messageText: textToSend });
      if (saved?.id) {
        setMessages((prev) => prev.map((m) => (m.id === optimisticMsg.id ? saved : m)));
      }
      window.dispatchEvent(new CustomEvent('cani_direct_chat_updated'));
    } catch (err) {
      setMessages((prev) => prev.filter((m) => m.id !== optimisticMsg.id));
      if (!customText) setInputText(textToSend);
      showToast(err?.message || 'Không gửi được tin nhắn.', 'error');
    } finally {
      setSending(false);
    }
  };

  const dockContent = (
    <div className={`direct-messenger-dock ${isMinimized ? 'minimized' : ''}`}>
      <div className="dock-header" onClick={() => { if (isMinimized) setIsMinimized(false); }}>
        <div className="dock-header-user">
          <span style={{ fontSize: '1rem' }}>💬</span>
          <div style={{ display: 'flex', flexDirection: 'column', minWidth: 0 }}>
            <span className="dock-header-title">{activeChat.targetUserName || activeChat.shiftName || 'Trao đổi nhân sự'}</span>
            {activeChat.shiftCode && !isMinimized && (
              <span style={{ fontSize: '0.68rem', color: '#bfdbfe' }}>Ca: {activeChat.shiftCode}</span>
            )}
          </div>
        </div>
        <div className="dock-header-actions" onClick={(e) => e.stopPropagation()}>
          {activeChat.shiftId && onOpenShiftDetail && !isMinimized && (
            <button type="button" className="dock-btn" onClick={() => onOpenShiftDetail(activeChat.shiftId)} title="Xem ca làm">Ca</button>
          )}
          <button type="button" className="dock-btn" onClick={() => setIsMinimized(!isMinimized)} title={isMinimized ? 'Mở rộng' : 'Thu nhỏ'}>
            {isMinimized ? '+' : '—'}
          </button>
          <button type="button" className="dock-btn" onClick={onClose} title="Đóng chat">✕</button>
        </div>
      </div>

      {!isMinimized && (
        <>
          <div className="dock-messages-body" ref={chatBodyRef} onScroll={handleScroll}>
            {activeChat.shiftCode && (
              <div style={{ background: '#eff6ff', border: '1px solid #bfdbfe', borderRadius: 6, padding: '4px 8px', fontSize: '0.74rem', color: '#1d4ed8', textAlign: 'center' }}>
                🏷️ Cuộc trò chuyện gắn với ca: <strong>{activeChat.shiftCode}</strong>
              </div>
            )}
            {loadingInitial && messages.length === 0 && (
              <div style={{ fontSize: '0.8rem', color: '#64748b', textAlign: 'center', padding: '1rem 0' }}>Đang tải tin nhắn...</div>
            )}
            {messages.map((m) => {
              const isMe = m.isMe || m.senderId === 'me';
              return (
                <div key={m.id} className={`dock-msg-item ${isMe ? 'me' : 'other'}`}>
                  {!isMe && <span style={{ fontSize: '0.68rem', color: '#64748b', fontWeight: 600, marginBottom: 2 }}>{m.senderName || 'Nhân sự'}</span>}
                  <div className="dock-msg-bubble">{m.messageText}</div>
                  <span className="dock-msg-time">{new Date(m.createdAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })}</span>
                </div>
              );
            })}
            {!loadingInitial && messages.length <= 1 && activeChat.type === 'SHIFT' && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 4, marginTop: 4 }}>
                <span style={{ fontSize: '0.72rem', color: '#64748b' }}>Gợi ý tin nhắn ca:</span>
                {QUICK_SHIFT_TEMPLATES.map((tmpl, idx) => (
                  <button key={idx} type="button" onClick={() => handleSend(tmpl)} style={{ background: '#ffffff', border: '1px solid #cbd5e1', borderRadius: 4, padding: '4px 8px', fontSize: '0.72rem', color: '#1e293b', textAlign: 'left', cursor: 'pointer' }}>
                    💡 {tmpl}
                  </button>
                ))}
              </div>
            )}
          </div>
          <form className="dock-footer" onSubmit={(e) => { e.preventDefault(); handleSend(); }}>
            <input type="text" className="dock-input" placeholder="Nhập tin nhắn..." value={inputText} onChange={(e) => setInputText(e.target.value)} disabled={sending} />
            <button type="submit" className="dock-send-btn" disabled={!inputText.trim() || sending} title="Gửi tin nhắn">➤</button>
          </form>
        </>
      )}
    </div>
  );

  return createPortal(dockContent, document.body);
};

export default DirectMessengerDock;
