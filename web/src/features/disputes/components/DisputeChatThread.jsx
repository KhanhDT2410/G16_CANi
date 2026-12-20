import { useState, useEffect } from 'react';
import DisputeSingleChatPane from './DisputeSingleChatPane';
import DisputeEvidencesModal from './DisputeEvidencesModal';
import { disputeApi } from '../api/disputeApi';

/**
 * Khung điều phối kênh hội thoại phân xử tranh chấp (ADM-03 / FE-11).
 * Hỗ trợ chuyển đổi tab giữa Worker và EO cho Admin/CSKH,
 * hiển thị số tin nhắn mới trên từng tab và tự động xóa badge khi bấm.
 * Tuân thủ < 200 dòng theo AGENTS.md.
 */
export const DisputeChatThread = ({
  dispute,
  chatData,
  onSendMessage,
  isSending = false,
  isArbitrator = false,
  onOpenDualModal,
  onOpenDetail,
}) => {
  const [activeTab, setActiveTab] = useState('WORKER');
  const [isEvidencesOpen, setIsEvidencesOpen] = useState(false);

  const workerChat = chatData?.workerConversation;
  const eoChat = chatData?.eoConversation;
  const isClosed =
    dispute?.status === 'FINAL_RESOLVED' ||
    chatData?.disputeStatus === 'FINAL_RESOLVED';
  const totalProofCount = (dispute?.shiftProofs?.length || 0) + (dispute?.evidences?.length || 0);

  // Tự động đánh dấu đọc tin khi người dùng hoặc trọng tài mở hội thoại
  useEffect(() => {
    if (!dispute?.id) return undefined;
    let active = true;
    const markReadAndNotify = async () => {
      try {
        if (!isArbitrator) {
          await disputeApi.markDisputeChatRead(dispute.id);
        } else {
          await disputeApi.markDisputeChatRead(dispute.id, activeTab);
          if (activeTab === 'WORKER' && workerChat) workerChat.unreadCount = 0;
          if (activeTab === 'EO' && eoChat) eoChat.unreadCount = 0;
        }
      } catch {
        // Bỏ qua lỗi đọc ngầm
      } finally {
        if (active) window.dispatchEvent(new Event('cani:dispute_chat_updated'));
      }
    };
    markReadAndNotify();
    return () => { active = false; };
  }, [dispute?.id, activeTab, isArbitrator]);

  if (!dispute) return null;

  // Đối với bên tham gia (Worker hoặc EO): Chỉ hiển thị hội thoại 1-1 với CSKH/Admin
  if (!isArbitrator) {
    const singleChat = workerChat || eoChat;
    return (
      <div className="dispute-chat-thread-container">
        <div className="dispute-thread-top-nav" style={{ justifyContent: 'space-between', padding: '0.55rem 0.9rem' }}>
          <span style={{ fontSize: '0.82rem', fontWeight: 700, color: '#334155' }}>
            Kênh đối chất với CSKH &amp; Quản trị viên
          </span>
          <div className="thread-nav-side-actions">
            {onOpenDetail && (
              <button
                type="button"
                className="thread-side-action-btn"
                onClick={() => onOpenDetail(dispute)}
              >
                Chi tiết &amp; Phán quyết
              </button>
            )}
            <button
              type="button"
              className={`thread-side-action-btn btn-evidences-compact ${totalProofCount > 0 ? 'has-items' : ''}`}
              onClick={() => setIsEvidencesOpen(true)}
            >
              Xem bằng chứng ({totalProofCount})
            </button>
          </div>
        </div>
        <div className="dispute-thread-active-content">
          <DisputeSingleChatPane
            disputeId={dispute.id}
            partyChat={singleChat}
            partyTitle="CSKH & Quản trị viên"
            partyRoleLabel="Trọng tài"
            onSendMessage={onSendMessage}
            isSending={isSending}
            isArbitrator={false}
            isClosed={isClosed}
            placeholder="Nhập ý kiến giải trình hoặc phản hồi gửi CSKH & Quản trị viên..."
          />
        </div>
        <DisputeEvidencesModal
          isOpen={isEvidencesOpen}
          onClose={() => setIsEvidencesOpen(false)}
          dispute={dispute}
        />
      </div>
    );
  }

  // Đối với Trọng tài (Admin / CSKH): Tab chọn bên trao đổi + nút Toàn màn hình
  const workerName = workerChat?.userName || dispute.complainantName || 'Nhân sự';
  const eoName = eoChat?.userName || dispute.respondentName || 'Ban tổ chức';

  const workerUnread = workerChat?.unreadCount || 0;
  const eoUnread = eoChat?.unreadCount || 0;

  const handleSelectTab = async (tab) => {
    setActiveTab(tab);
    if (dispute?.id) {
      try {
        await disputeApi.markDisputeChatRead(dispute.id, tab);
      } catch {
        // Bỏ qua lỗi đọc ngầm
      }
      if (tab === 'WORKER' && workerChat) workerChat.unreadCount = 0;
      if (tab === 'EO' && eoChat) eoChat.unreadCount = 0;
      window.dispatchEvent(new Event('cani:dispute_chat_updated'));
    }
  };

  return (
    <div className="dispute-chat-thread-container">
      {/* Thanh điều hướng 3 nút đều nhau cho Admin */}
      <div className="dispute-thread-top-nav">
        <button
          type="button"
          className={`thread-nav-btn ${activeTab === 'WORKER' ? 'active' : ''}`}
          onClick={() => handleSelectTab('WORKER')}
        >
          <span className="nav-btn-role">Nhân sự</span>
          <span className="nav-btn-name">{workerName}</span>
          {workerUnread > 0 && (
            <span className="tab-unread-dot" title={`${workerUnread} tin nhắn mới`} />
          )}
        </button>

        <button
          type="button"
          className={`thread-nav-btn ${activeTab === 'EO' ? 'active' : ''}`}
          onClick={() => handleSelectTab('EO')}
        >
          <span className="nav-btn-role">Ban tổ chức</span>
          <span className="nav-btn-name">{eoName}</span>
          {eoUnread > 0 && (
            <span className="tab-unread-dot" title={`${eoUnread} tin nhắn mới`} />
          )}
        </button>

        <div className="thread-nav-side-actions">
          {onOpenDualModal && (
            <button
              type="button"
              className="thread-side-action-btn btn-fullscreen-compact"
              onClick={onOpenDualModal}
              title="Mở song song 2 bên trên màn hình rộng"
            >
              Toàn màn hình
            </button>
          )}
          <button
            type="button"
            className={`thread-side-action-btn btn-evidences-compact ${totalProofCount > 0 ? 'has-items' : ''}`}
            onClick={() => setIsEvidencesOpen(true)}
            title="Xem nội dung khiếu nại và bằng chứng"
          >
            Xem bằng chứng ({totalProofCount})
          </button>
        </div>
      </div>

      {/* Nội dung hội thoại của tab đang chọn */}
      <div className="dispute-thread-active-content">
        {activeTab === 'WORKER' ? (
          <DisputeSingleChatPane
            disputeId={dispute.id}
            partyChat={workerChat}
            targetParty="WORKER"
            partyRolePrefix="Nhân sự"
            partyName={workerName}
            partyRoleLabel="Nhân sự"
            onSendMessage={onSendMessage}
            isSending={isSending}
            isArbitrator={true}
            isClosed={isClosed}
            placeholder="Chỉ đạo hoặc yêu cầu bổ sung chứng cứ gửi Nhân sự..."
          />
        ) : (
          <DisputeSingleChatPane
            disputeId={dispute.id}
            partyChat={eoChat}
            targetParty="EO"
            partyRolePrefix="Ban tổ chức"
            partyName={eoName}
            partyRoleLabel="Ban tổ chức"
            onSendMessage={onSendMessage}
            isSending={isSending}
            isArbitrator={true}
            isClosed={isClosed}
            placeholder="Nhập yêu cầu gửi ban tổ chức..."
          />
        )}
      </div>

      <DisputeEvidencesModal
        isOpen={isEvidencesOpen}
        onClose={() => setIsEvidencesOpen(false)}
        dispute={dispute}
      />
    </div>
  );
};

export default DisputeChatThread;
