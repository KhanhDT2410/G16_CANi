import { useState, useMemo, useEffect } from 'react';
import { useAuth } from '../../auth';
import { useDisputes } from '../hooks/useDisputes';
import { filterAndSortDisputes, hasDisputeUnread } from '../types/dispute.constants';
import DisputeQueueSidebar from './DisputeQueueSidebar';
import DisputeConversationWorkspace from './DisputeConversationWorkspace';
import DisputeQueueTable from './DisputeQueueTable';
import DisputeTopHeader from './DisputeTopHeader';
import CreateDisputeWizard from './CreateDisputeWizard';
import DisputeDecisionModal from './DisputeDecisionModal';
import DisputeDetailModal from './DisputeDetailModal';
import AddEvidenceModal from './AddEvidenceModal';
import EscalateModal from './EscalateModal';
import TransferDisputeModal from './TransferDisputeModal';
import './Disputes.css';

const DISPUTE_PAGE_SIZE = 10;

export const DisputeCenterView = ({ initialDisputeId = null }) => {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const isArbitrator = isAdmin || user?.role === 'CUSTOMER_CARE';

  const {
    queue, myQueue, resolvedQueue, myDisputes, ccStaff, selectedDispute, loading, listError,
    loadQueue, loadMyQueue, loadResolvedQueue, loadMyDisputes, loadCcStaff, loadDisputeDetail,
    createDispute, addEvidence, assignDispute, issueDecision, escalateDispute,
  } = useDisputes(isArbitrator ? 'queue' : 'my');

  const [activeDisputeId, setActiveDisputeId] = useState(initialDisputeId);
  const [viewMode, setViewMode] = useState('SPLIT');
  const [modalType, setModalType] = useState(null);
  const [modalDispute, setModalDispute] = useState(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [queueFilter, setQueueFilter] = useState('ALL');
  const [queueScope, setQueueScope] = useState('ALL');
  const [currentPage, setCurrentPage] = useState(0);

  const scopedList = !isArbitrator ? myDisputes : queueScope === 'MINE' ? myQueue : queueScope === 'RESOLVED' ? resolvedQueue : queue;
  const riskCount = useMemo(() => scopedList.filter((item) => item.slaAtRisk).length, [scopedList]);
  const unreadTotalCount = useMemo(
    () => scopedList.filter((i) => hasDisputeUnread(i, isArbitrator)).length,
    [scopedList, isArbitrator]
  );

  const handleRefreshDisputes = () => {
    if (!isArbitrator) return loadMyDisputes();
    if (queueScope === 'MINE') return loadMyQueue();
    if (queueScope === 'RESOLVED') return loadResolvedQueue();
    loadQueue();
    loadResolvedQueue();
  };

  const filteredQueue = useMemo(
    () => filterAndSortDisputes(scopedList, queueFilter, searchTerm, isArbitrator),
    [scopedList, queueFilter, searchTerm, isArbitrator]
  );

  const totalPages = Math.max(1, Math.ceil(filteredQueue.length / DISPUTE_PAGE_SIZE));
  const safePage = Math.min(currentPage, totalPages - 1);
  const paginatedQueue = useMemo(
    () => filteredQueue.slice(safePage * DISPUTE_PAGE_SIZE, (safePage + 1) * DISPUTE_PAGE_SIZE),
    [filteredQueue, safePage]
  );

  useEffect(() => {
    setCurrentPage(0);
  }, [queueScope, queueFilter, searchTerm]);

  useEffect(() => {
    if (initialDisputeId) {
      setActiveDisputeId(initialDisputeId);
      setViewMode('SPLIT');
      const idx = filteredQueue.findIndex((i) => i.id === initialDisputeId);
      if (idx >= 0) {
        setCurrentPage(Math.floor(idx / DISPUTE_PAGE_SIZE));
      }
    }
  }, [initialDisputeId, filteredQueue]);

  useEffect(() => {
    if (modalType === 'create') return undefined;
    const pollActiveScope = () => {
      if (typeof document !== 'undefined' && document.visibilityState !== 'visible') return;
      if (!isArbitrator) loadMyDisputes({ silent: true });
      else if (queueScope === 'MINE') loadMyQueue({ silent: true });
      else if (queueScope === 'RESOLVED') loadResolvedQueue({ silent: true });
      else loadQueue({ silent: true });
    };
    const timer = setInterval(pollActiveScope, 15000);
    return () => clearInterval(timer);
  }, [isArbitrator, queueScope, modalType, loadQueue, loadMyQueue, loadResolvedQueue, loadMyDisputes]);

  useEffect(() => {
    if (paginatedQueue.length === 0) {
      if (activeDisputeId && !initialDisputeId) setActiveDisputeId(null);
      return;
    }
    if (!activeDisputeId || !paginatedQueue.some((i) => i.id === activeDisputeId)) {
      setActiveDisputeId(paginatedQueue[0].id);
    }
  }, [paginatedQueue, activeDisputeId, initialDisputeId]);

  useEffect(() => {
    if (viewMode === 'SPLIT' && activeDisputeId) {
      loadDisputeDetail(activeDisputeId);
    }
  }, [viewMode, activeDisputeId, loadDisputeDetail]);

  const currentDispute = useMemo(() => {
    if (!activeDisputeId) return null;
    return selectedDispute?.id === activeDisputeId
      ? selectedDispute
      : (filteredQueue.find((i) => i.id === activeDisputeId) || null);
  }, [selectedDispute, activeDisputeId, filteredQueue]);

  const openModal = (type, d) => { setModalDispute(d); setModalType(type); };
  const closeModal = () => { setModalType(null); setModalDispute(null); };

  if (modalType === 'create') {
    return (
      <div className="disputes-container">
        <CreateDisputeWizard
          onCancel={closeModal}
          onSubmit={createDispute}
          existingDisputes={myDisputes}
        />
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
            queue={paginatedQueue}
            selectedId={currentDispute?.id}
            onSelect={setActiveDisputeId}
            queueFilter={queueFilter}
            setQueueFilter={setQueueFilter}
            queueScope={queueScope}
            setQueueScope={(scope) => { setQueueScope(scope); setQueueFilter('ALL'); setCurrentPage(0); }}
            totalCount={queue.length}
            resolvedCount={resolvedQueue.length}
            myCount={isArbitrator ? myQueue.length : myDisputes.length}
            riskCount={riskCount}
            unreadCount={unreadTotalCount}
            searchTerm={searchTerm}
            setSearchTerm={setSearchTerm}
            showScopeSwitcher={isArbitrator}
            error={listError}
            onRetry={handleRefreshDisputes}
            page={safePage}
            totalPages={filteredQueue.length > 0 ? totalPages : 0}
            totalElements={filteredQueue.length}
            onPageChange={setCurrentPage}
          />
          <div className="dispute-split-workspace">
            {currentDispute ? (
              <DisputeConversationWorkspace
                dispute={currentDispute}
                onBack={() => setViewMode('TABLE')}
                onAssign={assignDispute}
                onDecide={(d) => openModal('decision', d)}
                onEscalate={(d) => openModal('escalate', d)}
                onTransfer={(d) => { openModal('transfer', d); loadCcStaff(); }}
                onAddEvidence={(d) => openModal('evidence', d)}
                onOpenDetail={(d) => openModal('detail', d)}
                isArbitrator={isArbitrator}
                isAdmin={isAdmin}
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
          queue={paginatedQueue}
          loading={loading}
          error={listError}
          onRetry={handleRefreshDisputes}
          isArbitrator={isArbitrator}
          isAdmin={isAdmin}
          page={safePage}
          totalPages={filteredQueue.length > 0 ? totalPages : 0}
          totalElements={filteredQueue.length}
          onPageChange={setCurrentPage}
          onSelect={(id) => { setActiveDisputeId(id); setViewMode('SPLIT'); }}
          onAssign={assignDispute}
          onDecide={(d) => openModal('decision', d)}
          onTransfer={(d) => { openModal('transfer', d); loadCcStaff(); }}
          onAddEvidence={(d) => openModal('evidence', d)}
          onEscalate={(d) => openModal('escalate', d)}
          onViewDetail={(d) => { loadDisputeDetail(d.id); openModal('detail', d); }}
        />
      )}

      {modalType === 'decision' && modalDispute && (
        <DisputeDecisionModal dispute={modalDispute} onClose={closeModal} onSubmit={issueDecision} />
      )}
      {modalType === 'escalate' && modalDispute && (
        <EscalateModal dispute={modalDispute} onClose={closeModal} onSubmit={escalateDispute} />
      )}
      {modalType === 'evidence' && modalDispute && (
        <AddEvidenceModal dispute={modalDispute} onClose={closeModal} onSubmit={addEvidence} />
      )}
      {modalType === 'detail' && modalDispute && (
        <DisputeDetailModal
          dispute={selectedDispute?.id === modalDispute.id ? selectedDispute : modalDispute}
          isAdmin={isAdmin}
          onClose={closeModal}
          onAddEvidence={!isArbitrator ? (d) => openModal('evidence', d) : undefined}
          onEscalate={!isArbitrator ? (d) => openModal('escalate', d) : undefined}
        />
      )}
      {modalType === 'transfer' && modalDispute && (
        <TransferDisputeModal dispute={modalDispute} staff={ccStaff} onClose={closeModal} onSubmit={assignDispute} />
      )}
    </div>
  );
};

export default DisputeCenterView;
