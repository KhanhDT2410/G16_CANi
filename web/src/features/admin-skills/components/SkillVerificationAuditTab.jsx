import {
  useSkillVerificationAudit,
  VERIFICATION_STATUS_LABELS,
  VERIFICATION_STATUS_OPTIONS,
} from '../hooks/useSkillVerificationAudit';
import { VerificationDetailModal } from './VerificationDetailModal';

const formatShortDate = (iso) => {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? String(iso) : d.toLocaleDateString('vi-VN');
};

const statusClass = (status) => {
  if (status === 'APPROVED') return 'active';
  if (status === 'REVOKED' || status === 'REJECTED') return 'revoked';
  return 'inactive';
};

export const SkillVerificationAuditTab = () => {
  const {
    items,
    loading,
    statusFilter,
    setStatusFilter,
    keyword,
    setKeyword,
    selectedDetail,
    detailLoading,
    revoking,
    openDetail,
    closeDetail,
    handleRevoke,
    refresh,
  } = useSkillVerificationAudit();

  return (
    <>
      <div className="admin-skills-filter-bar">
        <input
          type="text"
          className="admin-skills-search-input"
          placeholder="Tìm theo tên nhân sự, kỹ năng, đơn vị cấp, số hiệu..."
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
        />

        <select
          className="admin-skills-select"
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
        >
          {VERIFICATION_STATUS_OPTIONS.map((opt) => (
            <option key={opt.value} value={opt.value}>
              {opt.label}
            </option>
          ))}
        </select>

        <button
          type="button"
          className="admin-skills-btn-secondary"
          onClick={refresh}
          disabled={loading}
        >
          Làm mới
        </button>
      </div>

      <div className="admin-skills-table-card">
        {loading ? (
          <div className="admin-skills-empty-state">Đang tải danh sách hồ sơ chứng chỉ AI...</div>
        ) : items.length === 0 ? (
          <div className="admin-skills-empty-state">Không có hồ sơ thẩm định nào phù hợp bộ lọc.</div>
        ) : (
          <table className="admin-skills-table">
            <thead>
              <tr>
                <th>Nhân sự</th>
                <th>Kỹ năng</th>
                <th>Đơn vị cấp</th>
                <th>Trạng thái</th>
                <th>Điểm SP</th>
                <th>Ngày nộp</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {items.map((row) => (
                <tr key={row.id}>
                  <td><strong>{row.workerName || '—'}</strong></td>
                  <td>{row.skillName || row.jobType || '—'}</td>
                  <td>{row.institution || '—'}</td>
                  <td>
                    <span className={`skill-badge-status ${statusClass(row.status)}`}>
                      {VERIFICATION_STATUS_LABELS[row.status] || row.status}
                    </span>
                  </td>
                  <td>+{row.spAwarded ?? 0}</td>
                  <td>{formatShortDate(row.createdAt)}</td>
                  <td className="skill-actions-cell">
                    <button
                      type="button"
                      className="skill-action-btn edit"
                      disabled={detailLoading}
                      onClick={() => openDetail(row.id)}
                    >
                      {row.status === 'APPROVED' ? 'Xem / Thu hồi' : 'Xem chi tiết'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <VerificationDetailModal
        detail={selectedDetail}
        onClose={closeDetail}
        onRevoke={handleRevoke}
        revoking={revoking}
      />
    </>
  );
};
