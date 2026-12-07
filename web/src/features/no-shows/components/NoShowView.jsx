import React from 'react';
import { useNoShows } from '../hooks/useNoShows';
import { NoShowStatsCards } from './NoShowStatsCards';
import { NoShowTable } from './NoShowTable';
import { NoShowDetailModal } from './NoShowDetailModal';
import { ManualMarkNoShowModal } from './ManualMarkNoShowModal';
import './NoShow.css';

/**
 * Màn hình trung tâm quản lý Vi Phạm Vắng Mặt (No-show - UC-88) (< 200 dòng)
 */
export const NoShowView = ({ onNavigateAppeal }) => {
  const {
    items,
    candidates,
    stats,
    loading,
    scanning,
    submitting,
    keyword,
    setKeyword,
    statusFilter,
    setStatusFilter,
    selectedItem,
    preselectedAssignmentId,
    detailModalOpen,
    manualModalOpen,
    setManualModalOpen,
    handleOpenDetail,
    handleCloseDetail,
    handleOpenManualModal,
    handleManualMark,
    handleUpdateRecord,
    handleTriggerScan,
    refresh,
  } = useNoShows();

  return (
    <div className="noshow-container">
      {/* Header Bar */}
      <div className="noshow-header-bar">
        <div>
          <h2 className="noshow-title">Quản Lý Vi Phạm Vắng Mặt</h2>
          <p className="noshow-sub">
            Theo dõi, chế tài vắng mặt ca làm việc và kích hoạt điều phối nhân sự thay thế
          </p>
        </div>

        <div className="noshow-actions">
          <button
            type="button"
            className="btn-noshow-manual"
            onClick={() => handleOpenManualModal('')}
          >
            Đánh Dấu Thủ Công
          </button>

          <button
            type="button"
            className="btn-noshow-scan"
            onClick={handleTriggerScan}
            disabled={scanning}
          >
            {scanning ? 'Đang quét hệ thống...' : 'Quét Vi Phạm Ngay'}
          </button>

          <button
            type="button"
            className="btn-noshow-refresh"
            onClick={refresh}
            title="Tải lại dữ liệu"
          >
            Làm Mới
          </button>
        </div>
      </div>

      {/* Stats Cards */}
      <NoShowStatsCards stats={stats} />

      {/* Filter Bar */}
      <div className="noshow-filter-bar" style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'center' }}>
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          style={{ padding: '10px 14px', borderRadius: '8px', border: '1px solid #d1d5db', fontSize: '0.875rem', background: '#fff', fontWeight: 600 }}
        >
          <option value="RECORDED">Đã ghi nhận vắng mặt ({items.length})</option>
          <option value="CONFIRMED">Đã xác nhận nhận ca - Chưa điểm danh ({candidates.length})</option>
        </select>

        <input
          type="text"
          className="noshow-search-input"
          style={{ flex: 1, minWidth: '240px' }}
          placeholder="Tìm theo tên nhân sự, email, sự kiện, vị trí công việc..."
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
        />
      </div>

      {/* Table */}
      {statusFilter === 'CONFIRMED' ? (
        <div className="noshow-table-container">
          {candidates.length === 0 ? (
            <div className="empty-state">Không có phân công đã xác nhận nào đang chờ điểm danh.</div>
          ) : (
            <table className="noshow-table">
              <thead>
                <tr>
                  <th>Nhân Sự</th>
                  <th>Sự Kiện &amp; Ca Trực</th>
                  <th>Thời Gian Ca</th>
                  <th>Trạng Thái</th>
                  <th style={{ textAlign: 'center' }}>Thao Tác</th>
                </tr>
              </thead>
              <tbody>
                {candidates.map((c) => (
                  <tr key={c.assignmentId}>
                    <td>
                      <div className="worker-info-meta">
                        <span className="worker-name">{c.workerName}</span>
                        <span className="worker-email">{c.workerEmail}</span>
                      </div>
                    </td>
                    <td>
                      <div style={{ fontWeight: 600, color: '#111827' }}>{c.eventName}</div>
                      <div style={{ fontSize: '0.8125rem', color: '#6b7280' }}>{c.shiftCode ? `[${c.shiftCode}] ` : ''}{c.shiftRole}</div>
                    </td>
                    <td>
                      <div style={{ fontSize: '0.8125rem' }}>
                        {c.shiftStartTime ? new Date(c.shiftStartTime).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }) : 'Chưa có'}
                      </div>
                    </td>
                    <td>
                      <span className="noshow-badge badge-warning">Đã xác nhận (Chưa điểm danh)</span>
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <button
                        type="button"
                        className="btn-view-detail"
                        style={{ color: '#dc2626', borderColor: '#fecaca', background: '#fef2f2' }}
                        onClick={() => handleOpenManualModal(c.assignmentId)}
                      >
                        Đánh dấu vắng mặt
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      ) : (
        <NoShowTable
          items={items}
          loading={loading}
          onSelectDetail={handleOpenDetail}
        />
      )}

      {/* Detail Modal */}
      {detailModalOpen && (
        <NoShowDetailModal
          item={selectedItem}
          onClose={handleCloseDetail}
          onNavigateAppeal={onNavigateAppeal}
          onUpdate={handleUpdateRecord}
          submitting={submitting}
        />
      )}

      {/* Manual Mark Modal */}
      {manualModalOpen && (
        <ManualMarkNoShowModal
          isOpen={manualModalOpen}
          onClose={() => setManualModalOpen(false)}
          onSubmit={handleManualMark}
          submitting={submitting}
          candidates={candidates}
          initialAssignmentId={preselectedAssignmentId}
        />
      )}
    </div>
  );
};
