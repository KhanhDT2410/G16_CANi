import { createContext, useContext } from 'react';

export const SupportChatContext = createContext(null);

/**
 * Hook truy cập state và actions dùng chung cho cả SupportChatWidget (bong bóng nổi)
 * và EOSupportChatPanel (tab Chat trực tuyến CSKH).
 */
export function useSupportChat() {
  const ctx = useContext(SupportChatContext);
  if (!ctx) {
    throw new Error('useSupportChat must be used within a SupportChatProvider');
  }
  return ctx;
}
