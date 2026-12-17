import React from 'react';
import { CHAT_FILTER_TABS } from '../types/directChat.constants';
import DirectChatConversationPane from './DirectChatConversationPane';
import './DirectChat.css';

/**
 * Giao diện Split-View 2 cột cho mục "Tin nhắn nhân sự" (EO Portal).
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DirectChatSplitView = ({
  conversations = [],
  loading = false,
  filterType = 'ALL',
  onFilterChange,
  searchTerm = '',
  onSearchChange,
  counts = {},
  activeChat,
  onSelectChat,
  onOpenShiftDetail,
}) => {
  const formatTimeAgo = (isoStr) => {
    if (!isoStr) return '—';
    try {
      const diffMins = Math.floor((Date.now() - new Date(isoStr).getTime()) / 60000);
      if (diffMins < 1) return 'Vừa xong';
      if (diffMins < 60) return `${diffMins} phút trước`;
      const diffHours = Math.floor(diffMins / 60);
      if (diffHours < 24) return `${diffHours} giờ trước`;
      return new Date(isoStr).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit' });
    } catch {
      return '—';
    }
  };

  return (
    <div className="direct-split-container">
      <div className="direct-split-sidebar">
        <div className="direct-split-search-box">
          <input
            type="text"
            className="direct-chat-search-input"
            placeholder="Tìm theo tên nhân sự, SĐT, mã ca..."
            value={searchTerm}
            onChange={(e) => onSearchChange?.(e.target.value)}
          />
        </div>

        <div className="direct-split-filter-row">
          {CHAT_FILTER_TABS.map((tab) => {
            const countVal =
              tab.id === 'ALL'
                ? counts.all
                : tab.id === 'UNREAD'
                ? counts.unread
                : tab.id === 'SHIFT'
                ? counts.shift
                : counts.direct;
            return (
              <button
                key={tab.id}
                type="button"
                className={`direct-chat-filter-btn ${filterType === tab.id ? 'active' : ''}`}
                onClick={() => onFilterChange?.(tab.id)}
              >
                <span>{tab.label}</span>
                {countVal > 0 && <span className="direct-filter-count">{countVal}</span>}
              </button>
            );
          })}
        </div>

        <div className="direct-split-list">
          {loading && conversations.length === 0 ? (
            <div className="direct-split-list-empty">Đang tải danh sách tin nhắn...</div>
          ) : conversations.length === 0 ? (
            <div className="direct-split-list-empty">
              {searchTerm
                ? 'Không tìm thấy cuộc trò chuyện nào phù hợp.'
                : 'Chưa có cuộc trò chuyện nào với nhân sự.'}
            </div>
          ) : (
            conversations.map((conv) => {
              const hasUnread = (conv.unreadCount || 0) > 0;
              const isSelected = activeChat?.id === conv.id;
              const isShift = conv.type === 'SHIFT';

              return (
                <button
                  key={conv.id}
                  type="button"
                  className={`direct-split-card ${isSelected ? 'selected' : ''} ${hasUnread ? 'unread' : ''}`}
                  onClick={() => onSelectChat?.(conv)}
                >
                  <div className="direct-split-avatar small">
                    {conv.targetUserName ? conv.targetUserName.charAt(0).toUpperCase() : 'W'}
                  </div>
                  <div className="direct-split-card-body">
                    <div className="direct-split-card-top">
                      <span className="direct-split-card-name">
                        {conv.targetUserName || 'Nhân sự CANi'}
                      </span>
                      <span className="direct-split-card-time">
                        {formatTimeAgo(conv.lastMessageAt)}
                      </span>
                    </div>
                    <div className="direct-split-card-mid">
                      <span className="direct-split-card-preview">
                        {conv.lastMessagePreview || 'Chưa có tin nhắn'}
                      </span>
                      {hasUnread && (
                        <span className="direct-unread-badge">+{conv.unreadCount}</span>
                      )}
                    </div>
                    <div className="direct-split-card-tag">
                      {isShift && conv.shiftCode ? `Ca: ${conv.shiftCode}` : 'Trực tiếp 1-1'}
                    </div>
                  </div>
                </button>
              );
            })
          )}
        </div>
      </div>

      <div className="direct-split-main">
        <DirectChatConversationPane
          activeChat={activeChat}
          onOpenShiftDetail={onOpenShiftDetail}
        />
      </div>
    </div>
  );
};

export default DirectChatSplitView;

