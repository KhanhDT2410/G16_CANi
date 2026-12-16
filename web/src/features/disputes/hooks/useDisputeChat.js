import { useState, useEffect, useCallback, useRef } from 'react';
import { disputeApi } from '../api/disputeApi';
import { showToast } from '../../../components/common/Toast';

const isConversationEqual = (a, b) => {
  const aMsgs = a?.messages || [];
  const bMsgs = b?.messages || [];
  if (aMsgs.length !== bMsgs.length) return false;
  const aLast = aMsgs[aMsgs.length - 1];
  const bLast = bMsgs[bMsgs.length - 1];
  return aLast?.id === bLast?.id && (a?.unreadCount || 0) === (b?.unreadCount || 0);
};

/**
 * Custom hook quản lý trạng thái tải & gửi tin nhắn đối chất thời gian thực cho một tranh chấp.
 */
export const useDisputeChat = (disputeId, isArbitrator) => {
  const [chatData, setChatData] = useState(null);
  const [isSending, setIsSending] = useState(false);
  const inFlightRef = useRef(false);

  const fetchChat = useCallback(async (isSilent = false) => {
    if (!disputeId || inFlightRef.current) return;
    inFlightRef.current = true;
    try {
      const data = await disputeApi.getDisputeChat(disputeId);
      if (data) {
        setChatData((prev) => {
          if (!prev) return data;
          if (
            isConversationEqual(prev.workerConversation, data.workerConversation) &&
            isConversationEqual(prev.eoConversation, data.eoConversation) &&
            prev.disputeStatus === data.disputeStatus
          ) {
            return prev;
          }
          return data;
        });
      }
    } catch (err) {
      if (!isSilent) console.error('Lỗi tải dữ liệu chat:', err);
    } finally {
      inFlightRef.current = false;
    }
  }, [disputeId]);

  useEffect(() => {
    setChatData(null);
    inFlightRef.current = false;
    const isTabVisible = () =>
      typeof document === 'undefined' || document.visibilityState === 'visible';

    if (isTabVisible()) {
      fetchChat(false);
    }

    const interval = setInterval(() => {
      if (isTabVisible()) {
        fetchChat(true);
      }
    }, 5000);

    const handleVisibilityChange = () => {
      if (isTabVisible()) {
        fetchChat(true);
      }
    };
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      clearInterval(interval);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [fetchChat]);

  const sendMessage = async (payload) => {
    if (!disputeId) return;
    const target = payload.targetParty || 'WORKER';
    const tempId = `temp-${Date.now()}`;
    const optimisticMsg = {
      id: tempId,
      conversationId: target === 'WORKER'
        ? chatData?.workerConversation?.conversationId
        : chatData?.eoConversation?.conversationId,
      senderId: 'me',
      senderName: isArbitrator ? 'Quản trị viên' : 'Tôi',
      senderRole: isArbitrator ? 'ADMIN' : 'USER',
      messageText: payload.messageText,
      attachmentUrl: payload.attachmentUrl,
      isMe: true,
      createdAt: new Date().toISOString(),
    };

    setChatData((prev) => {
      if (!prev) return prev;
      const key = target === 'WORKER' ? 'workerConversation' : 'eoConversation';
      const conv = prev[key] || { party: target, messages: [] };
      return { ...prev, [key]: { ...conv, messages: [...(conv.messages || []), optimisticMsg] } };
    });

    setIsSending(true);
    try {
      const sentMsg = await disputeApi.sendDisputeChatMessage(disputeId, payload);
      if (sentMsg) {
        setChatData((prev) => {
          if (!prev) return prev;
          const key = target === 'WORKER' ? 'workerConversation' : 'eoConversation';
          const conv = prev[key];
          if (!conv) return prev;
          return {
            ...prev,
            [key]: {
              ...conv,
              messages: (conv.messages || []).map((m) => (m.id === tempId ? sentMsg : m)),
            },
          };
        });
      }
      return sentMsg;
    } catch (err) {
      setChatData((prev) => {
        if (!prev) return prev;
        const key = target === 'WORKER' ? 'workerConversation' : 'eoConversation';
        const conv = prev[key];
        if (!conv) return prev;
        return {
          ...prev,
          [key]: {
            ...conv,
            messages: (conv.messages || []).filter((m) => m.id !== tempId),
          },
        };
      });
      const msg = err?.response?.data?.message || err?.userMessage || 'Không thể gửi tin nhắn đối chất.';
      showToast(msg, 'error');
      throw err;
    } finally {
      setIsSending(false);
    }
  };

  return { chatData, isSending, sendMessage };
};
