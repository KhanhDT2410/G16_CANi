import { useState, useMemo, useEffect } from 'react';
import { useAuth } from '../../auth';
import { useDisputes } from '../hooks/useDisputes';
import { filterAndSortDisputes } from '../types/dispute.constants';
import DisputeQueueSidebar from './DisputeQueueSidebar';
import DisputeConversationWorkspace from './DisputeConversationWorkspace';
import DisputeQueueTable from './DisputeQueueTable';
import DisputeTopHeader from './DisputeTopHeader';
import CreateDisputeWizard from './CreateDisputeWizard';
import DisputeDecisionModal from './DisputeDecisionModal';
import EscalateModal from './EscalateModal';
import TransferDisputeModal from './TransferDisputeModal';
import './Disputes.css';

/**
 * Màn hình Trung tâm Xử lý Tranh chấp & Khiếu nại (ADM-03).
 * Mặc định hiển thị giao diện đối thoại trực tiếp kết nối cơ sở dữ liệu thật.
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DisputeCenterView = () => {
  const { user } = useAuth();
  const isArbitrator = user?.role === 'ADMIN' || user?.role === 'CUSTOMER_CARE';

  const {
    queue, myQueue, resolvedQueue, myDisputes, ccStaff, selectedDispute, loading,
    loadQueue, loadMyQueue, loadResolvedQueue, loadMyDisputes, loadCcStaff, loadDisputeDetail,
    createDispute, addEvidence, assignDispute, issueDecision, escalateDispute,
  } = useDisputes(isArbitrator ? 'queue' : 'my');

  const [activeDisputeId, setActiveDisputeId] = useState(null);
  const [viewMode, setViewMode] = useState('SPLIT');
  const [modalType, setModalType] = useState(null);
  const [modalDispute, setModalDispute] = useState(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [queueFilter, setQueueFilter] = useState('ALL');
  const [queueScope, setQueueScope] = useState('ALL');

  const scopedList = !isArbitrator ? myDisputes : queueScope === 'MINE' ? myQueue : queueScope === 'RESOLVED' ? resolvedQueue : queue;
  const riskCount = useMemo(() => scopedList.filter((item) => item.slaAtRisk).length, [scopedList]);
  const unreadTotalCount = useMemo(
    () => scopedList.filter((i) => (i.unreadCount || 0) > 0 || (i.workerUnreadCount || 0) > 0 || (i.eoUnreadCount || 0) > 0).length,
    [scopedList]
  );
  const handleRefreshDisputes = () => {
    if (!isArbitrator) return loadMyDisputes();
    if (queueScope === 'MINE') return loadMyQueue();
    if (queueScope === 'RESOLVED') return loadResolvedQueue();
    loadQueue();
    loadResolvedQueue();
  };

  const filteredQueue = useMemo(
    () => filterAndSortDisputes(scopedList, queueFilter, searchTerm),
    [scopedList, queueFilter, searchTerm]
  );

  useEffect(() => {
    if (modalType === 'create') return undefined;
    const pollActiveScope = () => {
      if (typeof document !== 'undefined' && document.visibilityState !== 'visible') return;
      if (!isArbitrator) {
        loadMyDisputes({ silent: true });
      } else if (queueScope === 'MINE') {
        loadMyQueue({ silent: true });
      } else if (queueScope === 'RESOLVED') {
        loadResolvedQueue({ silent: true });
      } else {
        loadQueue({ silent: true });
      }
    };
    const timer = setInterval(pollActiveScope, 15000);
    return () => clearInterval(timer);
  }, [isArbitrator, queueScope, modalType, loadQueue, loadMyQueue, loadResolvedQueue, loadMyDisputes]);

  useEffect(() => {
    if (filteredQueue.length === 0) {
      if (activeDisputeId) setActiveDisputeId(null);
      return;
    }
    if (!activeDisputeId || !filteredQueue.some((i) => i.id === activeDisputeId)) {
      setActiveDisputeId(filteredQueue[0].id);
    }
  }, [filteredQueue, activeDisputeId]);

  useEffect(() => {
    if (activeDisputeId) {
      loadDisputeDetail(activeDisputeId);
    }
  }, [activeDisputeId, loadDisputeDetail]);

  const currentDispute = useMemo(() => {
    if (!activeDisputeId) return null;
    return selectedDispute?.id === activeDisputeId
      ? selectedDispute
      : (filteredQueue.find((i) => i.id === activeDisputeId) || null);
  }, [selectedDispute, activeDisputeId, filteredQueue]);

  const handleSelectDispute = (id) => {
    setActiveDisputeId(id);
  };

  const handleSendMessage = async (disputeId, payload) => {
    await addEvidence(disputeId, payload);
  };

  const openDecision = (d) => { setModalDispute(d); setModalType('decision'); };
  const openEscalate = (d) => { setModalDispute(d); setModalType('escalate'); };
  const openTransfer = (d) => { setModalDispute(d); setModalType('transfer'); loadCcStaff(); };

  if (modalType === 'create') {
    return (
      <div className="disputes-container">
        <CreateDisputeWizard onCancel={() => setModalType(null)} onSubmit={createDispute} />
      </div>
    );
  }

  return (
    <div className="disputes-container">
      <DisputeTopHeader
        viewMode={viewMode}
        setViewMode={setViewMode}
        onRefresh={handleRefreshDisputes}
        isArbitrator={isArbitrator}
        onOpenCreate={() => setModalType('create')}
      />

      {viewMode === 'SPLIT' ? (
        <div className="dispute-split-layout">
          <DisputeQueueSidebar
            queue={filteredQueue}
            selectedId={currentDispute?.id}
            onSelect={handleSelectDispute}
            queueFilter={queueFilter}
            setQueueFilter={setQueueFilter}
            queueScope={queueScope}
            setQueueScope={(scope) => { setQueueScope(scope); setQueueFilter('ALL'); }}
            totalCount={queue.length}
            resolvedCount={resolvedQueue.length}
            myCount={isArbitrator ? myQueue.length : myDisputes.length}
            riskCount={riskCount}
            unreadCount={unreadTotalCount}
            searchTerm={searchTerm}
            setSearchTerm={setSearchTerm}
            showScopeSwitcher={isArbitrator}
          />
          <div className="dispute-split-workspace">
            {currentDispute ? (
              <DisputeConversationWorkspace
                dispute={currentDispute}
                onBack={() => setViewMode('TABLE')}
                onAssign={assignDispute}
                onDecide={openDecision}
                onEscalate={openEscalate}
                onTransfer={openTransfer}
                onSendMessage={handleSendMessage}
                isSending={loading}
                isArbitrator={isArbitrator}
              />
            ) : (
              <div className="empty-workspace-state">
                <span>{filteredQueue.length === 0 ? 'Hiện không có đơn khiếu nại nào.' : 'Chọn một đơn khiếu nại từ danh sách bên trái.'}</span>
              </div>
            )}
          </div>
        </div>
      ) : (
        <DisputeQueueTable
          queue={filteredQueue}
          loading={loading}
          isArbitrator={isArbitrator}
          onSelect={(id) => { handleSelectDispute(id); setViewMode('SPLIT'); }}
          onAssign={assignDispute}
          onDecide={openDecision}
          onTransfer={openTransfer}
        />
      )}

      {modalType === 'decision' && modalDispute && (
        <DisputeDecisionModal dispute={modalDispute} onClose={() => setModalType(null)} onSubmit={issueDecision} />
      )}
      {modalType === 'escalate' && modalDispute && (
        <EscalateModal dispute={modalDispute} onClose={() => setModalType(null)} onSubmit={escalateDispute} />
      )}
      {modalType === 'transfer' && modalDispute && (
        <TransferDisputeModal dispute={modalDispute} staff={ccStaff} onClose={() => setModalType(null)} onSubmit={assignDispute} />
      )}
    </div>
  );
};

export default DisputeCenterView;
