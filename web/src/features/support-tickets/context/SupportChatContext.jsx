import { useState, useRef, useEffect, useCallback, useMemo } from 'react';
import { useLocation } from 'react-router-dom';
import { useAuth } from '../../auth';
import { supportChatApi } from '../api/supportChatApi';
import { showToast } from '../../../components/common/Toast';
import { SupportChatContext } from '../hooks/useSupportChat';

const buildWelcomeMessage = (fullName) => ({
  id: 'welcome',
  isBot: true,
  senderName: 'CSKH CANi',
  text: `Xin chào ${fullName || 'bạn'}! Đội ngũ Chăm Sóc Khách Hàng CANi đang trực tuyến. Chúng tôi có thể hỗ trợ gì cho sự kiện và ca làm việc của bạn hôm nay?`,
  time: 'Vừa xong',
});

/**
 * SupportChatProvider - Nguồn sự thật duy nhất (Single Source of Truth)
 * đồng bộ tin nhắn, trạng thái hiển thị (ẩn/hiện) và hành vi nổi/nhúng
 * giữa bong bóng chat nổi (SupportChatWidget) và tab Chat trực tuyến CSKH (EOSupportChatPanel).
 */
export const SupportChatProvider = ({ children }) => {
  const { user } = useAuth();
  const location = useLocation();
  const isStaff = user?.role === 'ADMIN' || user?.role === 'CUSTOMER_CARE';

  const isInlineChatActive = useMemo(() => {
    if (!location.pathname.startsWith('/eo')) return false;
    const params = new URLSearchParams(location.search);
    return params.get('tab') === 'support' && params.get('section') === 'chat';
  }, [location.pathname, location.search]);

  const [isFloatingOpen, setIsFloatingOpen] = useState(false);
  const [isFloatingMinimized, setIsFloatingMinimized] = useState(false);
  const [isPoppedOutInChatTab, setIsPoppedOutInChatTab] = useState(false);

  const [messages, setMessages] = useState(() => [buildWelcomeMessage(user?.fullName)]);
  const [loading, setLoading] = useState(false);
  const [sending, setSending] = useState(false);
  const [unreadCount, setUnreadCount] = useState(0);
  const [convStatus, setConvStatus] = useState('ACTIVE');
  const [activeShiftContext, setActiveShiftContext] = useState(null);
  const [pendingAttachment, setPendingAttachment] = useState(null);
  const [isUploading, setIsUploading] = useState(false);

  const localFaqMessagesRef = useRef([]);
  const prevInlineActiveRef = useRef(isInlineChatActive);
  const isFloatingMinimizedRef = useRef(isFloatingMinimized);
  const isInlineChatActiveRef = useRef(isInlineChatActive);
  const hasLoadedOnceRef = useRef(false);

  isFloatingMinimizedRef.current = isFloatingMinimized;
  isInlineChatActiveRef.current = isInlineChatActive;

  // Reset hội thoại cục bộ khi đổi tài khoản / đăng xuất
  const userFullNameRef = useRef(user?.fullName);
  userFullNameRef.current = user?.fullName;

  useEffect(() => {
    localFaqMessagesRef.current = [];
    hasLoadedOnceRef.current = false;
    setMessages([buildWelcomeMessage(userFullNameRef.current)]);
    setPendingAttachment(null);
    setActiveShiftContext(null);
    setUnreadCount(0);
    setConvStatus('ACTIVE');
    setIsFloatingOpen(false);
    setIsFloatingMinimized(false);
    setIsPoppedOutInChatTab(false);
  }, [user?.userId]);

  // Đồng bộ ẩn/hiện khi chuyển vào hoặc rời khỏi tab Chat trực tuyến CSKH
  useEffect(() => {
    const wasInline = prevInlineActiveRef.current;
    prevInlineActiveRef.current = isInlineChatActive;

    if (!wasInline && isInlineChatActive) {
      // Vừa mở tab Chat trực tuyến CSKH -> tự động ẩn bong bóng nổi để tránh chồng chéo
      setIsPoppedOutInChatTab(false);
      setIsFloatingOpen(false);
      setIsFloatingMinimized(false);
      setUnreadCount(0);
    } else if (wasInline && !isInlineChatActive) {
      // Rời tab Chat trực tuyến CSKH -> giữ nguyên cửa sổ nổi nếu user đã bấm "Mở cửa sổ nổi"
      setIsPoppedOutInChatTab(false);
    }
  }, [isInlineChatActive]);

  const fetchMessages = useCallback(async ({ showSpinner = false } = {}) => {
    if (!user || isStaff) return;
    if (showSpinner && !hasLoadedOnceRef.current) {
      setLoading(true);
    }
    try {
      const res = await supportChatApi.getMyConversation();
      if (!res?.messages) return;
      if (res?.conversation?.status) {
        setConvStatus(res.conversation.status);
      }

      const supportOnlyMessages = (res.messages || []).filter((m) => {
        const isFromStaff = m.senderRole === 'CUSTOMER_CARE' || m.senderRole === 'ADMIN';
        const isFromMe =
          (user?.userId && m.senderId && String(m.senderId) === String(user.userId)) ||
          (m.senderRole && user?.role && m.senderRole === user.role && m.senderRole !== 'WORKER');
        return isFromStaff || isFromMe;
      });

      const apiMessages = supportOnlyMessages.map((m) => {
        const isFromStaff = m.senderRole === 'CUSTOMER_CARE' || m.senderRole === 'ADMIN';
        return {
          id: m.id,
          isBot: isFromStaff,
          senderLabel: isFromStaff ? (m.senderName || 'CSKH CANi') : null,
          senderName: isFromStaff ? (m.senderName || 'CSKH CANi') : 'Tôi (Ban Tổ Chức)',
          shiftCode: m.shiftCode,
          shiftName: m.shiftName,
          text: m.messageText,
          attachmentUrl: m.attachmentUrl,
          time: m.createdAt
            ? new Date(m.createdAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })
            : '',
        };
      });

      const localMessages = localFaqMessagesRef.current || [];
      const combined = [...apiMessages, ...localMessages];

      setMessages((prev) => {
        const prevApiLen = prev.filter((p) => !p.isLocal && p.id !== 'welcome').length;
        if (
          prev.length === combined.length &&
          prev[prev.length - 1]?.id === combined[combined.length - 1]?.id &&
          prev[prev.length - 1]?.text === combined[combined.length - 1]?.text
        ) {
          return prev;
        }
        if (isFloatingMinimizedRef.current && !isInlineChatActiveRef.current && apiMessages.length > prevApiLen) {
          setUnreadCount((c) => c + (apiMessages.length - prevApiLen));
        }
        return combined.length > 0 ? combined : prev;
      });
      hasLoadedOnceRef.current = true;
    } catch {
      // Bỏ qua lỗi polling nền
    } finally {
      setLoading(false);
    }
  }, [user, isStaff]);

  const shouldPoll = Boolean(user && !isStaff && (isFloatingOpen || isInlineChatActive));
  useEffect(() => {
    if (!shouldPoll) return;
    fetchMessages({ showSpinner: true });
    const interval = setInterval(() => fetchMessages(), 4000);
    return () => clearInterval(interval);
  }, [shouldPoll, fetchMessages]);

  // Lắng nghe sự kiện mở bong bóng chat từ bất kỳ màn hình nào (kể cả shiftId = null)
  useEffect(() => {
    const handleOpenWithShift = (e) => {
      if (e.detail?.shiftId) {
        setActiveShiftContext(e.detail);
      }
      setIsFloatingOpen(true);
      setIsFloatingMinimized(false);
      setUnreadCount(0);
      if (isInlineChatActiveRef.current) {
        setIsPoppedOutInChatTab(true);
      }
    };
    window.addEventListener('cani_open_chat_shift', handleOpenWithShift);
    return () => window.removeEventListener('cani_open_chat_shift', handleOpenWithShift);
  }, []);

  const openFloatingChat = useCallback(() => {
    setIsFloatingOpen(true);
    setIsFloatingMinimized(false);
    setUnreadCount(0);
    if (isInlineChatActiveRef.current) {
      setIsPoppedOutInChatTab(true);
    }
  }, []);

  const minimizeFloatingChat = useCallback(() => {
    setIsFloatingMinimized(true);
  }, []);

  const restoreFloatingChat = useCallback(() => {
    setIsFloatingMinimized(false);
    setUnreadCount(0);
  }, []);

  const closeFloatingChat = useCallback(() => {
    setIsFloatingOpen(false);
    setIsFloatingMinimized(false);
    setIsPoppedOutInChatTab(false);
  }, []);

  const popOutToFloating = useCallback(() => {
    setIsPoppedOutInChatTab(true);
    setIsFloatingOpen(true);
    setIsFloatingMinimized(false);
    setUnreadCount(0);
    showToast('Đã mở bong bóng chat nổi ở góc màn hình!', 'info');
  }, []);

  const dockBackToInline = useCallback(() => {
    setIsPoppedOutInChatTab(false);
    setIsFloatingOpen(false);
    setIsFloatingMinimized(false);
    setUnreadCount(0);
  }, []);

  const uploadAttachment = useCallback(async (file) => {
    if (!file) return false;
    if (file.size > 10 * 1024 * 1024) {
      showToast('Dung lượng tệp không được vượt quá 10MB', 'error');
      return false;
    }
    setIsUploading(true);
    try {
      const res = await supportChatApi.uploadAttachment(file);
      if (res?.url) {
        setPendingAttachment({ url: res.url, name: file.name });
        showToast('Tải tệp thành công! Nhấn Gửi để chuyển tin nhắn.', 'success');
        return true;
      }
      return false;
    } catch (err) {
      showToast(err.response?.data?.message || 'Không thể tải tệp lên máy chủ', 'error');
      return false;
    } finally {
      setIsUploading(false);
    }
  }, []);

  const sendMessage = useCallback(async (customText = null) => {
    const textToSend = (customText || '').trim();
    const attachmentToSend = pendingAttachment;
    if ((!textToSend && !attachmentToSend) || sending || isUploading) return false;

    const finalMsgText = textToSend || (attachmentToSend ? `Đã gửi tệp đính kèm: ${attachmentToSend.name}` : '');
    const optimisticId = `local-pending-${Date.now()}`;
    const optimisticMsg = {
      id: optimisticId,
      isBot: false,
      senderName: 'Tôi (Ban Tổ Chức)',
      text: finalMsgText,
      attachmentUrl: attachmentToSend?.url || null,
      time: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }),
    };

    setMessages((prev) => [...prev, optimisticMsg]);
    setPendingAttachment(null);
    setSending(true);

    try {
      if (user) {
        await supportChatApi.sendUserMessage({
          messageText: finalMsgText,
          attachmentUrl: attachmentToSend?.url || null,
          shiftId: activeShiftContext?.shiftId || null,
        });
        setConvStatus('ACTIVE');
        await fetchMessages();
      }
      return true;
    } catch (err) {
      setMessages((prev) => prev.filter((m) => m.id !== optimisticId));
      if (attachmentToSend) setPendingAttachment(attachmentToSend);
      showToast('Không thể gửi tin nhắn: ' + (err.response?.data?.message || err.message), 'error');
      return false;
    } finally {
      setSending(false);
    }
  }, [pendingAttachment, sending, isUploading, user, activeShiftContext, fetchMessages]);

  const addQuickFaqMessages = useCallback((faq) => {
    const now = new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    const qMsg = {
      id: `local-faq-q-${Date.now()}`,
      isLocal: true,
      isBot: false,
      senderName: 'Tôi (Ban Tổ Chức)',
      text: faq.q || faq.question,
      time: now,
    };
    const aMsg = {
      id: `local-faq-a-${Date.now() + 1}`,
      isLocal: true,
      isBot: true,
      senderLabel: 'Trợ lý Câu hỏi thường gặp CANi',
      senderName: 'Trợ lý Câu hỏi thường gặp CANi',
      text: faq.a || faq.answer,
      time: now,
    };
    localFaqMessagesRef.current = [...localFaqMessagesRef.current, qMsg, aMsg];
    setMessages((prev) => [...prev, qMsg, aMsg]);
  }, []);

  const shouldShowFloatingWidget = !isStaff && (!isInlineChatActive || isPoppedOutInChatTab);

  const value = useMemo(() => ({
    messages,
    loading,
    sending,
    unreadCount,
    convStatus,
    activeShiftContext,
    pendingAttachment,
    isUploading,
    isInlineChatActive,
    isFloatingOpen,
    isFloatingMinimized,
    isPoppedOutInChatTab,
    shouldShowFloatingWidget,
    openFloatingChat,
    minimizeFloatingChat,
    restoreFloatingChat,
    closeFloatingChat,
    popOutToFloating,
    dockBackToInline,
    sendMessage,
    uploadAttachment,
    clearPendingAttachment: () => setPendingAttachment(null),
    clearActiveShiftContext: () => setActiveShiftContext(null),
    addQuickFaqMessages,
    refreshConversation: () => fetchMessages(),
  }), [
    messages,
    loading,
    sending,
    unreadCount,
    convStatus,
    activeShiftContext,
    pendingAttachment,
    isUploading,
    isInlineChatActive,
    isFloatingOpen,
    isFloatingMinimized,
    isPoppedOutInChatTab,
    shouldShowFloatingWidget,
    openFloatingChat,
    minimizeFloatingChat,
    restoreFloatingChat,
    closeFloatingChat,
    popOutToFloating,
    dockBackToInline,
    sendMessage,
    uploadAttachment,
    addQuickFaqMessages,
    fetchMessages,
  ]);

  return (
    <SupportChatContext.Provider value={value}>
      {children}
    </SupportChatContext.Provider>
  );
};

export default SupportChatProvider;
