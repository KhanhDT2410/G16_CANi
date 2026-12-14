import React from 'react';
import { Eye, Search, ShieldBan, Star, Users } from 'lucide-react';

const STATUS_LABELS = {
  CONFIRMED: 'Đã nhận ca',
  ACCEPTED: 'Đã nhận ca',
  PENDING: 'Chờ xác nhận',
  INVITED: 'Đã gửi lời mời',
  CHECKED_IN: 'Đã vào ca',
  CHECKED_OUT: 'Đã kết ca',
  COMPLETED: 'Đã hoàn thành',
  NO_SHOW: 'Vắng mặt không báo trước',
  CANCELLED: 'Đã hủy',
  REJECTED: 'Đã từ chối',
};

/**
 * EventDetailWorkersSection - Tab Tổng Hợp Nhân Sự Sự Kiện (bộ lọc, danh sách & phân trang).
 */
export default function EventDetailWorkersSection({
  shifts = [],
  eventWorkers = [],
  filteredWorkers = [],
  paginatedWorkers = [],
  loadingWorkers = false,
  workerShiftFilter,
  setWorkerShiftFilter,
  workerStatusFilter,
  setWorkerStatusFilter,
  searchWorker,
  setSearchWorker,
  safeWorkerPage,
  workerTotalPages,
  workerPageSize,
  setWorkerPage,
  formatTime,
  onOpenProfile,
  onBlockWorker,
}) {
  return (
    <div className="event-detail-workers-section">
      <div className="ed-workers-toolbar">
        <h4 className="ed-workers-heading">
          Nhân sự tham gia ({filteredWorkers.length}/{eventWorkers.length})
        </h4>

        <div className="ed-workers-filters">
          <select
            className="eo-form-input ed-filter-select"
            value={workerShiftFilter}
            onChange={(e) => {
              setWorkerShiftFilter(e.target.value);
              setWorkerPage(1);
            }}
            aria-label="Lọc nhân sự theo ca"
          >
            <option value="ALL">Tất cả các ca</option>
            {shifts.map((sh) => (
              <option key={sh.shiftId} value={String(sh.shiftId)}>
                {sh.jobType} ({formatTime(sh.startTime)})
              </option>
            ))}
          </select>

          <select
            className="eo-form-input ed-filter-select"
            value={workerStatusFilter}
            onChange={(e) => {
              setWorkerStatusFilter(e.target.value);
              setWorkerPage(1);
            }}
            aria-label="Lọc theo trạng thái điểm danh"
          >
            <option value="ALL">Mọi trạng thái</option>
            <option value="CHECKED_IN">Đã vào ca</option>
            <option value="WAITING">Chưa vào ca</option>
            <option value="NO_SHOW">Vắng mặt</option>
          </select>

          <div className="ed-search-wrap">
            <Search size={14} className="ed-search-icon" aria-hidden="true" />
            <input
              type="text"
              placeholder="Tìm tên, vị trí ca, SĐT..."
              className="eo-form-input ed-search-input"
              value={searchWorker}
              onChange={(e) => {
                setSearchWorker(e.target.value);
                setWorkerPage(1);
              }}
            />
          </div>
        </div>
      </div>

      {loadingWorkers ? (
        <div className="ed-workers-empty">
          <div className="cani-spinner" style={{ margin: '0 auto 0.75rem' }} />
          <span>Đang tải danh sách nhân sự sự kiện...</span>
        </div>
      ) : filteredWorkers.length === 0 ? (
        <div className="ed-workers-empty-box">
          <Users size={26} color="#94a3b8" aria-hidden="true" />
          <p className="ed-empty-title">Chưa có nhân sự tham gia.</p>
        </div>
      ) : (
        <>
          <div className="event-workers-list">
            {paginatedWorkers.map((w, idx) => {
              const isReliableHigh = (w.workerReliabilityScore || 100) >= 90;
              return (
                <div key={w.assignmentId || idx} className="event-worker-card">
                  <div className="worker-card-left">
                    <button
                      type="button"
                      className="ed-avatar-btn"
                      onClick={() => onOpenProfile(w.workerId || w.userId)}
                      title="Bấm để xem hồ sơ năng lực chi tiết"
                    >
                      {w.avatarUrl ? (
                        <img
                          src={w.avatarUrl}
                          alt={w.workerName}
                          className="worker-avatar-frame"
                          onError={(e) => {
                            e.target.style.display = 'none';
                          }}
                        />
                      ) : (
                        <div className="worker-avatar-placeholder">
                          {(w.workerName || 'W').charAt(0).toUpperCase()}
                        </div>
                      )}
                    </button>

                    <div className="worker-info-main">
                      <div className="worker-name-row">
                        <button
                          type="button"
                          className="worker-name-text ed-name-link"
                          onClick={() => onOpenProfile(w.workerId || w.userId)}
                          title="Bấm để xem hồ sơ năng lực chi tiết"
                        >
                          {w.workerName}
                        </button>
                        <span className="worker-age-badge">
                          {w.meetsMinimumAge === true
                            ? 'Đủ tuổi quy định'
                            : w.meetsMinimumAge === false
                              ? 'Chưa đủ tuổi tối thiểu'
                              : w.workerAge
                                ? `${w.workerAge} tuổi`
                                : 'Chưa xác minh tuổi'}
                        </span>
                        {w.yearsExperience > 0 && (
                          <span className="worker-age-badge ed-exp-badge">
                            {w.yearsExperience} năm kinh nghiệm
                          </span>
                        )}
                        <span className={`worker-reliability-pill ${isReliableHigh ? 'high' : ''}`}>
                          {w.workerReliabilityScore || 100}/100 Uy tín
                        </span>
                        <span className="ed-rating-pill">
                          <Star size={12} fill="#eab308" color="#eab308" aria-hidden="true" />
                          <span>{w.workerRatingAvg ? `${w.workerRatingAvg}` : '5.0'}</span>
                        </span>
                      </div>

                      <div className="worker-sub-row">
                        <span className="worker-job-tag">Ca: {w.jobType || w.shiftName || 'Nhân sự ca'}</span>
                        <span>
                          SĐT: <strong>{w.workerPhone || '09xx xxx xxx'}</strong>
                        </span>
                        {w.agreedWage && w.assignmentStatus !== 'NO_SHOW' && w.assignmentStatus !== 'CANCELLED' && (
                          <span>
                            Thù lao: <strong>{Number(w.agreedWage).toLocaleString()} đ</strong>
                          </span>
                        )}
                      </div>

                      {w.workerBio && <div className="ed-worker-bio">&ldquo;{w.workerBio}&rdquo;</div>}
                    </div>
                  </div>

                  <div className="ed-worker-actions">
                    {w.assignmentStatus === 'NO_SHOW' ||
                    w.assignmentStatus === 'CANCELLED' ||
                    w.assignmentStatus === 'REJECTED' ? (
                      <span className="ed-worker-status is-default">
                        {STATUS_LABELS[w.assignmentStatus]}
                      </span>
                    ) : w.assignmentStatus === 'COMPLETED' ? (
                      <span className="ed-worker-status is-checkedin">
                        ● {STATUS_LABELS.COMPLETED}
                      </span>
                    ) : w.checkinTime ? (
                      <span className="ed-worker-status is-checkedin">
                        ● Đã vào ca ({formatTime(w.checkinTime)})
                      </span>
                    ) : w.assignmentStatus === 'CONFIRMED' || w.assignmentStatus === 'ACCEPTED' ? (
                      <span className="ed-worker-status is-confirmed">Đã nhận ca (Chờ vào ca)</span>
                    ) : (
                      <span className="ed-worker-status is-default">
                        {STATUS_LABELS[w.assignmentStatus] || 'Đã phân công'}
                      </span>
                    )}

                    <button
                      type="button"
                      onClick={() => onOpenProfile(w.workerId || w.userId)}
                      className="ed-worker-btn-profile"
                      title="Xem chi tiết hồ sơ năng lực"
                    >
                      <Eye size={13} aria-hidden="true" />
                      <span>Xem hồ sơ</span>
                    </button>

                    {w.userId && (
                      <button
                        type="button"
                        onClick={() => onBlockWorker(w)}
                        className="ed-worker-btn-block"
                        title="Chặn nhân sự này không cho nhận ca trong tương lai"
                      >
                        <ShieldBan size={13} aria-hidden="true" />
                        <span>Chặn</span>
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>

          {filteredWorkers.length > workerPageSize && (
            <div className="ev-pagination-bar ed-pagination-box">
              <span className="ev-pagination-summary">
                Hiển thị{' '}
                <strong>
                  {(safeWorkerPage - 1) * workerPageSize + 1}–
                  {Math.min(safeWorkerPage * workerPageSize, filteredWorkers.length)}
                </strong>{' '}
                / <strong>{filteredWorkers.length}</strong> nhân sự
              </span>
              <div className="ev-pagination-controls">
                <button
                  type="button"
                  className="ev-page-btn"
                  disabled={safeWorkerPage <= 1}
                  onClick={() => setWorkerPage(safeWorkerPage - 1)}
                >
                  ← Trước
                </button>
                <span className="ed-page-indicator">
                  Trang {safeWorkerPage} / {workerTotalPages}
                </span>
                <button
                  type="button"
                  className="ev-page-btn"
                  disabled={safeWorkerPage >= workerTotalPages}
                  onClick={() => setWorkerPage(safeWorkerPage + 1)}
                >
                  Sau →
                </button>
              </div>
            </div>
          )}
        </>
      )}
    </div>
  );
}
