import React, { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useAdminShifts } from '../hooks/useAdminShifts';
import { useAdminWageReviews } from '../hooks/useAdminWageReviews';
import ShiftFilterBar from './ShiftFilterBar';
import ShiftTable from './ShiftTable';
import ShiftDetailModal from './ShiftDetailModal';
import ShiftActionModal from './ShiftActionModal';
import WageReviewTable from './WageReviewTable';
import WageReviewDetailModal from './WageReviewDetailModal';

/**
 * Giao diện Quản trị & Tra cứu Ca làm việc (Admin Shift Management View).
 * Hỗ trợ tra cứu, xem chi tiết và can thiệp chế tài trực tiếp.
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const AdminShiftView = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const initialTab = searchParams.get('subtab') === 'wage_reviews' ? 'wage_reviews' : 'shifts';
  const [activeSubTab, setActiveSubTab] = useState(initialTab);

  const {
    shifts,
    loading,
    searchTerm,
    statusFilter,
    page,
    totalPages,
    totalElements,
    selectedShift,
    detailLoading,
    isDetailOpen,
    actionLoading,
    setPage,
    handleSearchChange,
    handleStatusChange,
    fetchShifts,
    openDetailModal,
    closeDetailModal,
    handleCancelShift,
    handleSuspendShift,
    handleWarnEo,
  } = useAdminShifts();

  const [quickAction, setQuickAction] = useState(null);
  const wageReviews = useAdminWageReviews({ enabled: activeSubTab === 'wage_reviews' });

  const handleSwitchSubTab = (tab) => {
    setActiveSubTab(tab);
    const next = new URLSearchParams(searchParams);
    if (tab === 'wage_reviews') {
      next.set('subtab', 'wage_reviews');
    } else {
      next.delete('subtab');
    }
    setSearchParams(next, { replace: true });
  };

  const handleQuickActionConfirm = async (reason) => {
    if (!quickAction?.shift) return;
    let ok = false;
    if (quickAction.type === 'SUSPEND') {
      ok = await handleSuspendShift(quickAction.shift.shiftId, reason);
    } else if (quickAction.type === 'CANCEL') {
      ok = await handleCancelShift(quickAction.shift.shiftId, reason);
    } else if (quickAction.type === 'WARN') {
      ok = await handleWarnEo(quickAction.shift.shiftId, reason);
    }
    if (ok) setQuickAction(null);
  };

  return (
    <div className="tickets-container">
      <div style={{ display: 'flex', gap: '12px', borderBottom: '1px solid #e2e8f0', marginBottom: '16px', paddingBottom: '10px', paddingTop: '4px' }}>
        <button
          type="button"
          className="ticket-btn ticket-btn-primary"
          onClick={() => handleSwitchSubTab('shifts')}
          style={{
            background: activeSubTab === 'shifts' ? '#1d4ed8' : '#2563eb',
            borderColor: activeSubTab === 'shifts' ? '#1d4ed8' : '#2563eb',
            color: '#ffffff',
          }}
        >
          Danh sách ca làm việc
        </button>
        <button
          type="button"
          className="ticket-btn ticket-btn-primary"
          onClick={() => handleSwitchSubTab('wage_reviews')}
          style={{
            position: 'relative',
            overflow: 'visible',
            background: activeSubTab === 'wage_reviews' ? '#1d4ed8' : '#2563eb',
            borderColor: activeSubTab === 'wage_reviews' ? '#1d4ed8' : '#2563eb',
            color: '#ffffff',
          }}
        >
          <span>Kiểm duyệt mức lương</span>
          {wageReviews.pendingCount > 0 && (
            <span
              style={{
                position: 'absolute',
                top: '-7px',
                right: '-7px',
                minWidth: '18px',
                height: '18px',
                padding: '0 5px',
                background: '#ef4444',
                color: '#ffffff',
                borderRadius: '999px',
                fontSize: '0.7rem',
                fontWeight: 700,
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                lineHeight: 1,
                boxShadow: '0 1px 3px rgba(0, 0, 0, 0.2)',
              }}
            >
              {wageReviews.pendingCount}
            </span>
          )}
        </button>
      </div>

      {activeSubTab === 'wage_reviews' ? (
        <>
          <WageReviewTable
            reviews={wageReviews.reviews}
            loading={wageReviews.loading}
            error={wageReviews.error}
            statusFilter={wageReviews.statusFilter}
            onStatusChange={wageReviews.setStatusFilter}
            keyword={wageReviews.keyword}
            onKeywordChange={wageReviews.setKeyword}
            page={wageReviews.page}
            totalPages={wageReviews.totalPages}
            totalElements={wageReviews.totalElements}
            onPageChange={wageReviews.setPage}
            onRefresh={wageReviews.fetchReviews}
            onViewDetail={wageReviews.openDetailModal}
          />
          <WageReviewDetailModal
            review={wageReviews.selectedReview}
            loading={wageReviews.detailLoading}
            actionLoading={wageReviews.actionLoading}
            onClose={wageReviews.closeDetailModal}
            onApprove={wageReviews.handleApprove}
            onReject={wageReviews.handleReject}
          />
        </>
      ) : (
        <>
          {/* Thanh lọc & tìm kiếm */}
      <ShiftFilterBar
        searchTerm={searchTerm}
        onSearchChange={handleSearchChange}
        statusFilter={statusFilter}
        onStatusChange={handleStatusChange}
        onRefresh={fetchShifts}
        loading={loading}
      />

      {/* Bảng danh sách ca làm việc */}
      <ShiftTable
        shifts={shifts}
        loading={loading}
        page={page}
        totalPages={totalPages}
        totalElements={totalElements}
        onPageChange={setPage}
        onViewDetail={openDetailModal}
        onQuickAction={(shift, type) => setQuickAction({ shift, type })}
      />

      {/* Modal xem chi tiết ca làm & nhân sự tham gia */}
      {isDetailOpen && (
        <ShiftDetailModal
          shift={selectedShift}
          loading={detailLoading}
          actionLoading={actionLoading}
          onClose={closeDetailModal}
          onCancelShift={handleCancelShift}
          onSuspendShift={handleSuspendShift}
          onWarnEo={handleWarnEo}
        />
      )}

      {/* Modal xác nhận can thiệp nhanh trực tiếp từ bảng */}
      <ShiftActionModal
        isOpen={Boolean(quickAction)}
        actionType={quickAction?.type}
        shiftCode={quickAction?.shift?.shiftCode}
        loading={actionLoading}
        onClose={() => setQuickAction(null)}
        onConfirm={handleQuickActionConfirm}
      />
        </>
      )}
    </div>
  );
};

export default AdminShiftView;
