import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { directChatApi } from '../api/directChatApi';
import { showToast } from '../../../components/common/Toast';

const parseUnreadCounts = (payload) => {
  if (typeof payload === 'number') {
    const n = Math.max(0, payload);
    return { unreadConversations: n, unreadMessages: n };
  }
  if (payload && typeof payload === 'object') {
    const unreadConversations = Math.max(
      0,
      Number(
        payload.unreadConversations ??
          payload.unreadConversationsCount ??
          payload.totalUnreadConversations ??
          payload.unreadCount ??
          payload.count ??
          0
      ) || 0
    );
    const unreadMessages = Math.max(
      0,
      Number(payload.unreadMessages ?? payload.totalUnreadMessages ?? unreadConversations) || 0
    );
    return { unreadConversations, unreadMessages };
  }
  return { unreadConversations: 0, unreadMessages: 0 };
};

const isDocumentVisible = () =>
  typeof document === 'undefined' || document.visibilityState === 'visible';

const notifyNewIncomingMessage = (conversations, activeChatId) => {
  if (!Array.isArray(conversations) || conversations.length === 0) return;
  const target = conversations.find(
    (c) => (c.unreadCount || 0) > 0 && c.id !== activeChatId
  );
  if (!target) return;

  const sender = target.targetUserName || target.shiftName || 'Nhân sự';
  const shiftSuffix = target.shiftCode ? ` (${target.shiftCode})` : '';
  const preview = target.lastMessagePreview
    ? `: "${target.lastMessagePreview}"`
    : ' vừa gửi tin nhắn mới';
  showToast(`💬 ${sender}${shiftSuffix}${preview}`, 'info', 10000);
};

/**
 * Custom hook quản lý danh sách các cuộc hội thoại trao đổi của EO/Worker.
 * Khi chat đóng: chỉ gọi API đếm chưa đọc (/v1/chat/unread-count), 0 request lấy toàn bộ hội thoại.
 * Khi chat mở: tải & polling danh sách hội thoại (/v1/chat/conversations).
 * Tự động tạm dừng mọi polling khi tab trình duyệt bị ẩn.
 */
export const useDirectChat = (optionsOrInterval = {}) => {
  const normalizedOptions =
    typeof optionsOrInterval === 'number'
      ? { isOpen: true, pollIntervalMs: optionsOrInterval }
      : optionsOrInterval || {};

  const {
    isOpen = false,
    pollIntervalMs = 4000,
    unreadPollIntervalMs = 15000,
  } = normalizedOptions;

  const [conversations, setConversations] = useState([]);
  const [hasLoadedConversations, setHasLoadedConversations] = useState(false);
  const [unreadConversationsCount, setUnreadConversationsCount] = useState(0);
  const [loading, setLoading] = useState(false);
  const [activeChat, setActiveChat] = useState(null);
  const [filterType, setFilterType] = useState('ALL');
  const [searchTerm, setSearchTerm] = useState('');

  const prevUnreadMessagesRef = useRef(null);
  const activeChatIdRef = useRef(null);
  activeChatIdRef.current = activeChat?.id || null;

  const isChatActive = Boolean(isOpen || activeChat);

  const fetchUnreadCount = useCallback(async () => {
    if (!isDocumentVisible()) return;
    try {
      const data = await directChatApi.getUnreadCount();
      const { unreadConversations, unreadMessages } = parseUnreadCounts(data);
      setUnreadConversationsCount(unreadConversations);

      const prevMessages = prevUnreadMessagesRef.current;
      prevUnreadMessagesRef.current = unreadMessages;
      if (prevMessages !== null && unreadMessages > prevMessages) {
        const list = await directChatApi.getMyConversations();
        const safeList = Array.isArray(list) ? list : [];
        setConversations(safeList);
        setHasLoadedConversations(true);
        notifyNewIncomingMessage(safeList, activeChatIdRef.current);
      }
    } catch {
      /* Bỏ qua lỗi nền */
    }
  }, []);

  const fetchConversations = useCallback(async (isSilent = false) => {
    if (!isSilent) setLoading(true);
    try {
      const data = await directChatApi.getMyConversations();
      const list = Array.isArray(data) ? data : [];
      const nextUnreadMessages = list.reduce((sum, c) => sum + (c.unreadCount || 0), 0);

      const prevMessages = prevUnreadMessagesRef.current;
      prevUnreadMessagesRef.current = nextUnreadMessages;
      if (prevMessages !== null && nextUnreadMessages > prevMessages) {
        notifyNewIncomingMessage(list, activeChatIdRef.current);
      }

      setConversations(list);
      setHasLoadedConversations(true);
      setUnreadConversationsCount(list.filter((c) => (c.unreadCount || 0) > 0).length);
    } catch {
      /* Bỏ qua lỗi nền */
    } finally {
      if (!isSilent) setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isChatActive) {
      if (isDocumentVisible()) {
        fetchConversations(hasLoadedConversations);
      }
      const interval = setInterval(() => {
        if (isDocumentVisible()) {
          fetchConversations(true);
        }
      }, pollIntervalMs);

      const handleVisibilityChange = () => {
        if (isDocumentVisible()) {
          fetchConversations(true);
        }
      };
      document.addEventListener('visibilitychange', handleVisibilityChange);

      return () => {
        clearInterval(interval);
        document.removeEventListener('visibilitychange', handleVisibilityChange);
      };
    }

    // Khi chat đóng: chỉ lấy unread-count nhẹ, tuyệt đối không gọi getMyConversations()
    fetchUnreadCount();
    const interval = setInterval(() => {
      if (isDocumentVisible()) {
        fetchUnreadCount();
      }
    }, unreadPollIntervalMs);

    const handleVisibilityChange = () => {
      if (isDocumentVisible()) {
        fetchUnreadCount();
      }
    };
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      clearInterval(interval);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [
    isChatActive,
    hasLoadedConversations,
    fetchConversations,
    fetchUnreadCount,
    pollIntervalMs,
    unreadPollIntervalMs,
  ]);

  // Đồng bộ ngay khi pop-up gửi hoặc đọc tin nhắn
  useEffect(() => {
    const handleSyncUpdated = () => {
      if (isChatActive) {
        fetchConversations(true);
      } else {
        fetchUnreadCount();
      }
    };
    window.addEventListener('cani_direct_chat_updated', handleSyncUpdated);
    return () => window.removeEventListener('cani_direct_chat_updated', handleSyncUpdated);
  }, [isChatActive, fetchConversations, fetchUnreadCount]);

  // Lắng nghe sự kiện toàn cục để mở nhanh chat: ưu tiên ngữ cảnh Ca làm việc (in-shift) nếu có shiftId
  useEffect(() => {
    const handleOpenChat = async (e) => {
      const detail = e.detail;
      if (!detail) return;
      try {
        let res;
        if (detail.conversationId) {
          res = await directChatApi.getConversationDetail(detail.conversationId);
        } else if (detail.preferDirect && detail.targetUserId) {
          res = await directChatApi.openDirectConversation(detail.targetUserId);
        } else if (detail.shiftId) {
          res = await directChatApi.openShiftConversation(detail.shiftId);
        } else if (detail.targetUserId) {
          res = await directChatApi.openDirectConversation(detail.targetUserId);
        }
        if (res?.conversation) {
          setActiveChat({
            ...res.conversation,
            _initialMessages: Array.isArray(res.messages) ? res.messages : undefined,
          });
          fetchConversations(true);
          window.dispatchEvent(
            new CustomEvent('cani_direct_chat_read', { detail: { conversationId: res.conversation.id } })
          );
        }
      } catch (err) {
        showToast(err?.message || 'Không thể mở khung nhắn tin.', 'error');
      }
    };

    window.addEventListener('cani_open_direct_chat', handleOpenChat);
    return () => window.removeEventListener('cani_open_direct_chat', handleOpenChat);
  }, [fetchConversations]);

  const counts = useMemo(() => {
    const computedUnread = conversations.filter((c) => (c.unreadCount || 0) > 0).length;
    return {
      all: conversations.length,
      shift: conversations.filter((c) => c.type === 'SHIFT').length,
      direct: conversations.filter((c) => c.type === 'DIRECT').length,
      unread: isChatActive && hasLoadedConversations ? computedUnread : unreadConversationsCount,
    };
  }, [conversations, isChatActive, hasLoadedConversations, unreadConversationsCount]);

  const filteredConversations = useMemo(() => {
    return conversations.filter((c) => {
      if (filterType === 'SHIFT' && c.type !== 'SHIFT') return false;
      if (filterType === 'DIRECT' && c.type !== 'DIRECT') return false;
      if (filterType === 'UNREAD' && (c.unreadCount || 0) <= 0) return false;
      if (!searchTerm.trim()) return true;

      const term = searchTerm.toLowerCase();
      return (
        c.targetUserName?.toLowerCase().includes(term) ||
        c.targetUserPhone?.toLowerCase().includes(term) ||
        c.shiftCode?.toLowerCase().includes(term) ||
        c.shiftName?.toLowerCase().includes(term)
      );
    });
  }, [conversations, filterType, searchTerm]);

  return {
    conversations: filteredConversations,
    rawConversations: conversations,
    loading,
    activeChat,
    setActiveChat,
    filterType,
    setFilterType,
    searchTerm,
    setSearchTerm,
    counts,
    refresh: () => (isChatActive ? fetchConversations(false) : fetchUnreadCount()),
  };
};

export default useDirectChat;
