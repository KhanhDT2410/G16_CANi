import DisputeQueueCard from './DisputeQueueCard';

/**
 * Cột danh sách hàng đợi tranh chấp cho giao diện hội thoại Split-View (ADM-03).
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const DisputeQueueSidebar = ({
  queue = [],
  selectedId,
  onSelect,
  queueFilter,
  setQueueFilter,
  queueScope,
  setQueueScope,
  totalCount,
  resolvedCount = 0,
  myCount,
  riskCount,
  unreadCount = 0,
  searchTerm,
  setSearchTerm,
  showScopeSwitcher = true,
  error = null,
  onRetry,
  page = 0,
  totalPages = 0,
  totalElements = 0,
  onPageChange,
}) => {
  return (
    <div className="dispute-queue-sidebar">
      {/* Scope Switcher: Đang xử lý / Đã giải quyết / Giao tôi (chỉ cho CSKH & Admin) */}
      {showScopeSwitcher && (
        <div className="sidebar-scope-tabs">
          <button
            type="button"
            className={`scope-tab-btn ${queueScope === 'ALL' ? 'active' : ''}`}
            onClick={() => setQueueScope('ALL')}
          >
            Đang xử lý ({totalCount})
          </button>
          <button
            type="button"
            className={`scope-tab-btn ${queueScope === 'RESOLVED' ? 'active' : ''}`}
            onClick={() => setQueueScope('RESOLVED')}
          >
            Đã giải quyết ({resolvedCount})
          </button>
          <button
            type="button"
            className={`scope-tab-btn ${queueScope === 'MINE' ? 'active' : ''}`}
            onClick={() => setQueueScope('MINE')}
          >
            Giao tôi ({myCount})
          </button>
        </div>
      )}

      {/* Search Input */}
      <div className="sidebar-search-box">
        <input
          type="text"
          placeholder="Tìm theo tiêu đề hoặc mã..."
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
        />
        {searchTerm && (
          <button type="button" onClick={() => setSearchTerm('')}>✕</button>
        )}
      </div>

      {/* Status Filter Pills */}
      <div className="sidebar-filter-pills">
        <button
          type="button"
          className={`pill-btn ${queueFilter === 'ALL' ? 'active' : ''}`}
          onClick={() => setQueueFilter('ALL')}
        >
          Tất cả
        </button>
        {queueScope === 'RESOLVED' ? (
          <>
            <button type="button" className={`pill-btn ${queueFilter === 'RESOLVED' ? 'active' : ''}`} onClick={() => setQueueFilter('RESOLVED')}>
              Hòa giải thành
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'FINAL_RESOLVED' ? 'active' : ''}`} onClick={() => setQueueFilter('FINAL_RESOLVED')}>
              Phán quyết Quản trị viên
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'UNVERIFIED' ? 'active' : ''}`} onClick={() => setQueueFilter('UNVERIFIED')}>
              Không xác minh
            </button>
          </>
        ) : showScopeSwitcher ? (
          <>
            {unreadCount > 0 && (
              <button type="button" className={`pill-btn unread ${queueFilter === 'UNREAD' ? 'active' : ''}`} onClick={() => setQueueFilter('UNREAD')}>
                Chưa đọc ({unreadCount})
              </button>
            )}
            <button type="button" className={`pill-btn ${queueFilter === 'OPEN' ? 'active' : ''}`} onClick={() => setQueueFilter('OPEN')}>
              Chờ nhận
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'INVESTIGATING' ? 'active' : ''}`} onClick={() => setQueueFilter('INVESTIGATING')}>
              Đang điều tra
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'ESCALATED' ? 'active' : ''}`} onClick={() => setQueueFilter('ESCALATED')}>
              Kháng nghị
            </button>
            {riskCount > 0 && (
              <button type="button" className={`pill-btn risk ${queueFilter === 'SLA_RISK' ? 'active' : ''}`} onClick={() => setQueueFilter('SLA_RISK')}>
                Sắp hết hạn / Quá hạn ({riskCount})
              </button>
            )}
          </>
        ) : (
          <>
            {unreadCount > 0 && (
              <button type="button" className={`pill-btn unread ${queueFilter === 'UNREAD' ? 'active' : ''}`} onClick={() => setQueueFilter('UNREAD')}>
                Chưa đọc ({unreadCount})
              </button>
            )}
            <button type="button" className={`pill-btn ${queueFilter === 'IN_PROGRESS' ? 'active' : ''}`} onClick={() => setQueueFilter('IN_PROGRESS')}>
              Đang xử lý
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'ESCALATED' ? 'active' : ''}`} onClick={() => setQueueFilter('ESCALATED')}>
              Kháng nghị
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'RESOLVED' ? 'active' : ''}`} onClick={() => setQueueFilter('RESOLVED')}>
              Đã giải quyết
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'UNVERIFIED' ? 'active' : ''}`} onClick={() => setQueueFilter('UNVERIFIED')}>
              Không xác minh
            </button>
            <button type="button" className={`pill-btn ${queueFilter === 'FINAL_RESOLVED' ? 'active' : ''}`} onClick={() => setQueueFilter('FINAL_RESOLVED')}>
              Phán quyết cuối
            </button>
          </>
        )}
      </div>

      {/* Cards List */}
      <div className="sidebar-items-list">
        {error && queue.length === 0 ? (
          <div className="sidebar-empty">
            <div>{error}</div>
            {onRetry && (
              <button type="button" className="btn-quick-fill" style={{ marginTop: '0.5rem' }} onClick={onRetry}>
                Thử lại
              </button>
            )}
          </div>
        ) : queue.length === 0 ? (
          <div className="sidebar-empty">Không có đơn khiếu nại nào phù hợp</div>
        ) : (
          queue.map((item) => (
            <DisputeQueueCard
              key={item.id}
              item={item}
              isSelected={item.id === selectedId}
              onSelect={onSelect}
              isArbitrator={showScopeSwitcher}
            />
          ))
        )}
      </div>

      {totalPages > 1 && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '10px 12px',
            borderTop: '1px solid #e2e8f0',
            background: '#f8fafc',
            fontSize: '0.8rem',
            gap: '8px',
          }}
        >
          <span style={{ color: '#64748b' }}>
            {page + 1}/{totalPages} ({totalElements} phiếu)
          </span>
          <div style={{ display: 'flex', gap: '6px' }}>
            <button
              type="button"
              className="btn-quick-fill"
              style={{ margin: 0, padding: '4px 10px' }}
              disabled={page <= 0}
              onClick={() => onPageChange?.(page - 1)}
            >
              Trước
            </button>
            <button
              type="button"
              className="btn-quick-fill"
              style={{ margin: 0, padding: '4px 10px' }}
              disabled={page + 1 >= totalPages}
              onClick={() => onPageChange?.(page + 1)}
            >
              Sau
            </button>
          </div>
        </div>
      )}
    </div>
  );
};

export default DisputeQueueSidebar;
