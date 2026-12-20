import { DISPUTE_STATUS_CONFIG, DISPUTE_TYPE_LABELS, getEscalationEligibility } from '../types/dispute.constants';

const DisputeQueueTable = ({
  queue,
  loading,
  error = null,
  onRetry,
  onSelect,
  onAssign,
  onDecide,
  onTransfer,
  onAddEvidence,
  onEscalate,
  onViewDetail,
  isArbitrator = true,
  isAdmin = false,
  page = 0,
  totalPages = 0,
  totalElements = 0,
  onPageChange,
}) => {
  if (loading && (!queue || queue.length === 0)) {
    return <div className="dispute-empty">Đang tải dữ liệu hàng đợi...</div>;
  }

  if (error && (!queue || queue.length === 0)) {
    return (
      <div className="dispute-empty">
        <p>{error}</p>
        {onRetry && (
          <button type="button" className="btn-quick-fill" onClick={onRetry}>
            Thử lại
          </button>
        )}
      </div>
    );
  }

  if (!queue || queue.length === 0) {
    return (
      <div className="dispute-empty">
        <p>
          {isArbitrator
            ? 'Hiện không có đơn khiếu nại nào đang mở trong hàng đợi CSKH.'
            : 'Bạn chưa có đơn tranh chấp hoặc khiếu nại nào.'}
        </p>
      </div>
    );
  }

  return (
    <div className="dispute-table-card">
      <table className="dispute-table">
        <thead>
          <tr>
            <th>Mã đơn</th>
            <th>Loại tranh chấp</th>
            <th>Tiêu đề</th>
            <th>Tin nhắn mới</th>
            <th>Thời hạn xử lý</th>
            <th>Trạng thái</th>
            <th>Người phụ trách</th>
            <th style={{ textAlign: 'right' }}>Thao tác</th>
          </tr>
        </thead>
        <tbody>
          {queue.map((item) => {
            const statusConfig = DISPUTE_STATUS_CONFIG[item.status] || {
              label: item.status,
              badgeClass: 'badge-status-open',
            };
            const typeLabel = DISPUTE_TYPE_LABELS[item.type] || item.type;
            const slaDate = item.slaDeadline ? new Date(item.slaDeadline).toLocaleString('vi-VN') : '—';

            return (
              <tr key={item.id}>
                <td>
                  <code style={{ fontSize: '0.8rem' }}>{item.id?.substring(0, 8)}...</code>
                </td>
                <td>
                  <span style={{ fontWeight: 500 }}>{typeLabel}</span>
                </td>
                <td>
                  <span title={item.title}>{item.title}</span>
                </td>
                <td>
                  {(isArbitrator && (item.workerUnreadCount > 0 || item.eoUnreadCount > 0)) || item.unreadCount > 0 ? (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem' }}>
                      {isArbitrator && item.workerUnreadCount > 0 && (
                        <span className="unread-sender-pill worker">
                          Nhân sự ({item.workerUnreadCount})
                        </span>
                      )}
                      {isArbitrator && item.eoUnreadCount > 0 && (
                        <span className="unread-sender-pill eo">
                          Ban tổ chức ({item.eoUnreadCount})
                        </span>
                      )}
                      {(!isArbitrator || (!item.workerUnreadCount && !item.eoUnreadCount)) && item.unreadCount > 0 && (
                        <span className="unread-sender-pill default">
                          {item.unreadCount} tin mới
                        </span>
                      )}
                    </div>
                  ) : (
                    <span style={{ fontSize: '0.78rem', color: '#94a3b8' }}>Đã đọc</span>
                  )}
                </td>
                <td>
                  {(() => {
                    const isOverdue = !['RESOLVED', 'UNVERIFIED', 'FINAL_RESOLVED'].includes(item.status)
                      && item.slaDeadline
                      && new Date(item.slaDeadline).getTime() < Date.now();
                    return (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '0.2rem' }}>
                        <span style={{ color: isOverdue ? '#b91c1c' : 'inherit', fontWeight: isOverdue ? 600 : 400 }}>{slaDate}</span>
                        {isOverdue ? (
                          <span className="sla-overdue-badge">Đã quá hạn</span>
                        ) : item.slaAtRisk ? (
                          <span className="sla-risk-badge">Sắp hết hạn (&lt;24h)</span>
                        ) : null}
                      </div>
                    );
                  })()}
                </td>
                <td>
                  <span className={`dispute-badge ${statusConfig.badgeClass}`}>
                    {statusConfig.label}
                  </span>
                </td>
                <td>
                  {item.assignedToName ? (
                    <span style={{ fontWeight: 500 }}>{item.assignedToName}</span>
                  ) : item.assignedTo ? (
                    <code style={{ fontSize: '0.8rem' }}>{item.assignedTo.substring(0, 8)}...</code>
                  ) : (
                    <span style={{ color: 'var(--color-warning)', fontStyle: 'italic' }}>Chưa gán</span>
                  )}
                </td>
                <td style={{ textAlign: 'right', whiteSpace: 'nowrap' }}>
                  <div className="dispute-queue-actions">
                    <button
                      type="button"
                      className="btn-quick-fill btn-action-chat"
                      style={{ margin: 0, fontWeight: 600, color: 'var(--color-primary)', borderColor: 'var(--color-primary)' }}
                      onClick={() => onSelect(item.id)}
                      title="Mở không gian đối thoại và xử lý tranh chấp"
                    >
                      Mở đối thoại
                    </button>
                    {isArbitrator && item.status === 'OPEN' && (
                      <button
                        type="button"
                        className="btn-quick-fill"
                        style={{ margin: 0, color: 'var(--color-info)', borderColor: 'var(--color-info)' }}
                        onClick={() => onAssign(item.id)}
                      >
                        Nhận xử lý
                      </button>
                    )}
                    {isArbitrator && (item.status === 'OPEN' || item.status === 'INVESTIGATING') && (
                      <button
                        type="button"
                        className="btn-quick-fill"
                        style={{ margin: 0, color: 'var(--color-warning)', borderColor: 'var(--color-warning)' }}
                        onClick={() => onTransfer(item)}
                        title="Chuyển tranh chấp cho nhân sự Chăm sóc khách hàng khác"
                      >
                        Chuyển
                      </button>
                    )}
                    {((isArbitrator && item.status === 'INVESTIGATING') || (isAdmin && item.status === 'ESCALATED')) && (
                      <button
                        type="button"
                        className="btn-quick-fill"
                        style={{ margin: 0, color: 'var(--color-success)', borderColor: 'var(--color-success)' }}
                        onClick={() => onDecide(item)}
                      >
                        Phán quyết
                      </button>
                    )}
                    {!isArbitrator && onViewDetail && (
                      <button type="button" className="btn-quick-fill" style={{ margin: 0 }} onClick={() => onViewDetail(item)}>
                        Chi tiết
                      </button>
                    )}
                    {!isArbitrator && onAddEvidence && (item.status === 'OPEN' || item.status === 'INVESTIGATING') && (
                      <button
                        type="button"
                        className="btn-quick-fill"
                        style={{ margin: 0, color: '#0284c7', borderColor: '#bae6fd' }}
                        onClick={() => onAddEvidence(item)}
                      >
                        Bằng chứng
                      </button>
                    )}
                    {!isArbitrator && onEscalate && getEscalationEligibility(item).canEscalate && (
                      <button
                        type="button"
                        className="btn-quick-fill"
                        style={{ margin: 0, color: '#86198f', borderColor: '#d8b4fe' }}
                        onClick={() => onEscalate(item)}
                      >
                        Kháng nghị
                      </button>
                    )}
                  </div>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>

      {totalPages > 1 && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '12px 16px',
            borderTop: '1px solid #e2e8f0',
            fontSize: '0.85rem',
          }}
        >
          <span style={{ color: '#64748b' }}>Tổng {totalElements} phiếu</span>
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <button
              type="button"
              className="btn-quick-fill"
              style={{ margin: 0 }}
              disabled={page <= 0}
              onClick={() => onPageChange?.(page - 1)}
            >
              Trước
            </button>
            <span style={{ color: '#334155', fontWeight: 500 }}>
              Trang {page + 1} / {totalPages}
            </span>
            <button
              type="button"
              className="btn-quick-fill"
              style={{ margin: 0 }}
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

export default DisputeQueueTable;

