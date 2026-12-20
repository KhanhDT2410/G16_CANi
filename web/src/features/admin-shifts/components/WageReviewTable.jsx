import React from 'react';
import { RefreshCw, Search } from 'lucide-react';
import WageReviewBadge from '../../../components/common/WageReviewBadge';
import SkeletonLoader from '../../../components/common/SkeletonLoader';

const formatVnd = (v) => `${Number(v || 0).toLocaleString('vi-VN')} đ/h`;
const formatDateTime = (iso) => {
  if (!iso) return '—';
  return new Date(iso).toLocaleString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
};

export default function WageReviewTable({
  reviews,
  loading,
  error,
  statusFilter,
  onStatusChange,
  keyword,
  onKeywordChange,
  page,
  totalPages,
  totalElements,
  onPageChange,
  onRefresh,
  onViewDetail,
}) {
  return (
    <div>
      <div
        style={{
          display: 'flex',
          flexWrap: 'wrap',
          gap: '12px',
          alignItems: 'center',
          justifyContent: 'space-between',
          marginBottom: '16px',
        }}
      >
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '10px', alignItems: 'center' }}>
          <div style={{ position: 'relative', minWidth: '260px' }}>
            <Search
              size={15}
              style={{ position: 'absolute', left: '10px', top: '50%', transform: 'translateY(-50%)', color: '#94a3b8' }}
            />
            <input
              type="text"
              value={keyword}
              onChange={(e) => onKeywordChange(e.target.value)}
              placeholder="Tìm sự kiện, ca làm, nhà tổ chức..."
              style={{
                width: '100%',
                padding: '8px 12px 8px 32px',
                borderRadius: '8px',
                border: '1px solid #cbd5e1',
                fontSize: '0.88rem',
              }}
            />
          </div>

          <select
            value={statusFilter}
            onChange={(e) => onStatusChange(e.target.value)}
            style={{
              padding: '8px 12px',
              borderRadius: '8px',
              border: '1px solid #cbd5e1',
              fontSize: '0.88rem',
              background: '#fff',
            }}
          >
            <option value="PENDING">Chờ kiểm duyệt (PENDING)</option>
            <option value="APPROVED">Đã phê duyệt (APPROVED)</option>
            <option value="REJECTED">Bị từ chối (REJECTED)</option>
            <option value="ALL">Tất cả trạng thái</option>
          </select>
        </div>

        <button
          type="button"
          className="btn-secondary"
          onClick={onRefresh}
          disabled={loading}
          style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}
        >
          <RefreshCw size={14} />
          <span>Làm mới</span>
        </button>
      </div>

      {error && (
        <div
          style={{
            padding: '12px 14px',
            borderRadius: '8px',
            background: '#fef2f2',
            border: '1px solid #fecaca',
            color: '#991b1b',
            marginBottom: '12px',
            fontSize: '0.88rem',
          }}
        >
          {error}
        </div>
      )}

      {loading ? (
        <SkeletonLoader rows={5} />
      ) : reviews.length === 0 ? (
        <div style={{ textAlign: 'center', padding: '40px 16px', color: '#64748b', background: '#f8fafc', borderRadius: '10px' }}>
          Không có yêu cầu kiểm duyệt mức lương nào phù hợp.
        </div>
      ) : (
        <div style={{ overflowX: 'auto' }}>
          <table className="admin-table" style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.87rem' }}>
            <thead>
              <tr style={{ background: '#f8fafc', borderBottom: '1px solid #e2e8f0', textAlign: 'left' }}>
                <th style={{ padding: '10px 12px' }}>Sự kiện</th>
                <th style={{ padding: '10px 12px' }}>Ca làm việc</th>
                <th style={{ padding: '10px 12px' }}>Nhà tổ chức</th>
                <th style={{ padding: '10px 12px' }}>Lương đề xuất</th>
                <th style={{ padding: '10px 12px' }}>Mức lương tham khảo</th>
                <th style={{ padding: '10px 12px' }}>Chênh lệch</th>
                <th style={{ padding: '10px 12px' }}>Thời điểm gửi</th>
                <th style={{ padding: '10px 12px' }}>Trạng thái</th>
                <th style={{ padding: '10px 12px', textAlign: 'right' }}>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {reviews.map((item) => (
                <tr key={item.shiftId} style={{ borderBottom: '1px solid #f1f5f9' }}>
                  <td style={{ padding: '10px 12px', fontWeight: 600, color: '#0f172a' }}>{item.eventName || '—'}</td>
                  <td style={{ padding: '10px 12px' }}>{item.jobTitle || '—'}</td>
                  <td style={{ padding: '10px 12px' }}>
                    <div>{item.organizerName || '—'}</div>
                    {item.organizationName && (
                      <div style={{ fontSize: '0.76rem', color: '#64748b' }}>{item.organizationName}</div>
                    )}
                  </td>
                  <td style={{ padding: '10px 12px', fontWeight: 700, color: '#b45309', fontVariantNumeric: 'tabular-nums' }}>
                    {formatVnd(item.offeredHourlyWage)}
                  </td>
                  <td style={{ padding: '10px 12px', fontVariantNumeric: 'tabular-nums' }}>
                    {formatVnd(item.maximumRecommendedWage)}
                  </td>
                  <td style={{ padding: '10px 12px', fontWeight: 700, color: '#dc2626', fontVariantNumeric: 'tabular-nums' }}>
                    {item.deviationRatio ? `${item.deviationRatio}x` : '—'}
                  </td>
                  <td style={{ padding: '10px 12px', color: '#475569' }}>{formatDateTime(item.submittedAt)}</td>
                  <td style={{ padding: '10px 12px' }}>
                    <WageReviewBadge wageReview={{ status: item.status, reviewNote: item.reviewNote }} compact />
                  </td>
                  <td style={{ padding: '10px 12px', textAlign: 'right', whiteSpace: 'nowrap' }}>
                    <button
                      type="button"
                      className={
                        item.status === 'PENDING'
                          ? 'ticket-btn ticket-btn-danger ticket-btn-sm'
                          : 'ticket-btn ticket-btn-secondary ticket-btn-sm'
                      }
                      onClick={() => onViewDetail(item.shiftId)}
                      style={{ whiteSpace: 'nowrap' }}
                    >
                      {item.status === 'PENDING' ? 'Kiểm duyệt' : 'Chi tiết'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {totalPages > 1 && (
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '14px', fontSize: '0.85rem' }}>
          <span style={{ color: '#64748b' }}>Tổng {totalElements} yêu cầu</span>
          <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
            <button type="button" className="btn-secondary" disabled={page <= 0} onClick={() => onPageChange(page - 1)}>
              Trước
            </button>
            <span>Trang {page + 1} / {totalPages}</span>
            <button type="button" className="btn-secondary" disabled={page + 1 >= totalPages} onClick={() => onPageChange(page + 1)}>
              Sau
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
