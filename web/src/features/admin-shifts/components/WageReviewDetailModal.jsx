import React, { useEffect, useState } from 'react';
import { CheckCircle2, XCircle } from 'lucide-react';
import BaseModal from '../../../components/common/BaseModal';
import WageReviewBadge from '../../../components/common/WageReviewBadge';
import SkeletonLoader from '../../../components/common/SkeletonLoader';
import { showConfirm } from '../../../components/common/PromptModal';

const formatVnd = (v) => `${Number(v || 0).toLocaleString('vi-VN')} đ`;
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

export default function WageReviewDetailModal({
  review,
  loading = false,
  actionLoading = false,
  onClose,
  onApprove,
  onReject,
}) {
  const [note, setNote] = useState('');
  const [validationError, setValidationError] = useState('');
  const [confirming, setConfirming] = useState(false);

  useEffect(() => {
    setNote('');
    setValidationError('');
    setConfirming(false);
  }, [review?.shiftId, review?.requestId]);

  if (!review) return null;

  const isPending = review.status === 'PENDING';

  const handleApproveClick = async () => {
    setValidationError('');
    setConfirming(true);
    try {
      const confirmed = await showConfirm({
        title: 'Phê duyệt mức lương ca làm việc',
        description: `Xác nhận phê duyệt mức lương ${formatVnd(review.offeredHourlyWage)}/giờ cho ca "${review.jobTitle}"?`,
        confirmText: 'Phê duyệt',
        type: 'info',
      });
      if (!confirmed) return;
      await onApprove?.(review.shiftId, review.requestId, note);
    } finally {
      setConfirming(false);
    }
  };

  const handleRejectClick = async () => {
    const trimmed = note.trim();
    if (trimmed.length < 5) {
      setValidationError('Vui lòng nhập lý do từ chối tối thiểu 5 ký tự.');
      return;
    }
    setValidationError('');
    setConfirming(true);
    try {
      const confirmed = await showConfirm({
        title: 'Từ chối yêu cầu kiểm duyệt lương',
        description: `Xác nhận từ chối yêu cầu mức lương cho ca "${review.jobTitle}"?`,
        confirmText: 'Từ chối',
        type: 'danger',
      });
      if (!confirmed) return;
      await onReject?.(review.shiftId, review.requestId, trimmed);
    } finally {
      setConfirming(false);
    }
  };

  return (
    <BaseModal
      isOpen={Boolean(review) && !confirming}
      onClose={actionLoading ? undefined : onClose}
      disableClose={actionLoading}
      size="lg"
      title="Chi tiết kiểm duyệt mức lương"
      subtitle={review.eventName ? `Sự kiện: ${review.eventName}` : undefined}
      footer={
        isPending && !loading ? (
          <>
            <button type="button" className="cani-modal-btn-cancel" onClick={onClose} disabled={actionLoading}>
              Đóng
            </button>
            <button
              type="button"
              className="cani-modal-btn-confirm danger"
              onClick={handleRejectClick}
              disabled={actionLoading}
              style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}
            >
              <XCircle size={15} />
              <span>Từ chối</span>
            </button>
            <button
              type="button"
              className="cani-modal-btn-confirm primary"
              onClick={handleApproveClick}
              disabled={actionLoading}
              style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}
            >
              <CheckCircle2 size={15} />
              <span>{actionLoading ? 'Đang xử lý...' : 'Phê duyệt'}</span>
            </button>
          </>
        ) : (
          <button type="button" className="cani-modal-btn-cancel" onClick={onClose} disabled={actionLoading}>
            Đóng
          </button>
        )
      }
    >
      {loading ? (
        <SkeletonLoader rows={6} />
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', fontSize: '0.88rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <WageReviewBadge wageReview={{ status: review.status, reviewNote: review.reviewNote }} />
            <span style={{ color: '#64748b', fontSize: '0.8rem' }}>Gửi lúc: {formatDateTime(review.submittedAt)}</span>
          </div>

          {/* Section A: Organizer Information */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #e2e8f0', background: '#f8fafc' }}>
            <strong style={{ display: 'block', marginBottom: '8px', color: '#0f172a' }}>A. Thông tin Nhà tổ chức</strong>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '8px' }}>
              <div><span style={{ color: '#64748b' }}>Họ tên: </span><strong>{review.organizerName || '—'}</strong></div>
              <div><span style={{ color: '#64748b' }}>Tổ chức: </span><strong>{review.organizationName || '—'}</strong></div>
              <div><span style={{ color: '#64748b' }}>eKYC: </span><strong>{review.organizerVerificationStatus || '—'}</strong></div>
            </div>
          </div>

          {/* Section B: Event Information */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
            <strong style={{ display: 'block', marginBottom: '8px', color: '#0f172a' }}>B. Thông tin Sự kiện</strong>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
              <div><span style={{ color: '#64748b' }}>Tên sự kiện: </span><strong>{review.eventName || '—'}</strong></div>
              <div><span style={{ color: '#64748b' }}>Địa điểm: </span><span>{review.eventLocation || '—'}</span></div>
              <div style={{ gridColumn: '1 / -1' }}><span style={{ color: '#64748b' }}>Mô tả: </span><span>{review.eventDescription || 'Không có mô tả'}</span></div>
            </div>
          </div>

          {/* Section C: Shift Information */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
            <strong style={{ display: 'block', marginBottom: '8px', color: '#0f172a' }}>C. Thông tin Ca làm việc</strong>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '8px' }}>
              <div><span style={{ color: '#64748b' }}>Vị trí: </span><strong>{review.jobTitle || '—'}</strong></div>
              <div><span style={{ color: '#64748b' }}>Bắt đầu: </span><span>{formatDateTime(review.startTime)}</span></div>
              <div><span style={{ color: '#64748b' }}>Kết thúc: </span><span>{formatDateTime(review.endTime)}</span></div>
              <div><span style={{ color: '#64748b' }}>Số nhân sự: </span><strong>{review.requiredWorkers || 0}</strong></div>
              <div><span style={{ color: '#64748b' }}>Phụ cấp: </span><span>{formatVnd(review.allowance)}</span></div>
              <div><span style={{ color: '#64748b' }}>Chi phí dự kiến: </span><strong>{formatVnd(review.estimatedCost)}</strong></div>
            </div>
          </div>

          {/* Section D: Wage Comparison */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #fde68a', background: '#fffbeb' }}>
            <strong style={{ display: 'block', marginBottom: '8px', color: '#92400e' }}>D. Đối soát mức lương (Snapshot lúc gửi)</strong>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '8px', fontVariantNumeric: 'tabular-nums' }}>
              <div><span style={{ color: '#64748b' }}>Lương đề xuất: </span><strong style={{ color: '#b45309' }}>{formatVnd(review.offeredHourlyWage)}/h</strong></div>
              <div><span style={{ color: '#64748b' }}>Tối thiểu vùng/bậc: </span><span>{formatVnd(review.minimumWage)}/h</span></div>
              <div><span style={{ color: '#64748b' }}>Khuyên dùng: </span><span>{formatVnd(review.suggestedWage)}/h</span></div>
              <div><span style={{ color: '#64748b' }}>Tối đa tham khảo: </span><span>{formatVnd(review.maximumRecommendedWage)}/h</span></div>
              <div><span style={{ color: '#64748b' }}>Ngưỡng cảnh báo ({review.thresholdMultiplier || 3}x): </span><strong>{formatVnd(review.warningThreshold)}/h</strong></div>
              <div><span style={{ color: '#64748b' }}>Tỷ lệ chênh lệch: </span><strong style={{ color: '#dc2626' }}>{review.deviationRatio ? `${review.deviationRatio}x` : '—'}</strong></div>
            </div>
          </div>

          {/* Section E: Organizer Explanation */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
            <strong style={{ display: 'block', marginBottom: '6px', color: '#0f172a' }}>E. Giải trình của Nhà tổ chức</strong>
            <p style={{ margin: 0, color: review.explanation ? '#1e293b' : '#94a3b8' }}>
              {review.explanation || 'Nhà tổ chức không cung cấp giải trình bổ sung.'}
            </p>
          </div>

          {/* Section F: Admin Decision */}
          <div style={{ padding: '12px', borderRadius: '10px', border: '1px solid #e2e8f0', background: '#f8fafc' }}>
            <strong style={{ display: 'block', marginBottom: '8px', color: '#0f172a' }}>F. Quyết định của Quản trị viên</strong>
            {isPending ? (
              <div>
                <textarea
                  rows={3}
                  maxLength={1000}
                  value={note}
                  disabled={actionLoading}
                  onChange={(e) => {
                    setNote(e.target.value);
                    if (validationError) setValidationError('');
                  }}
                  placeholder="Nhập quyết định..."
                  style={{
                    width: '100%',
                    padding: '10px 12px',
                    borderRadius: '8px',
                    border: `1px solid ${validationError ? '#ef4444' : '#cbd5e1'}`,
                    fontSize: '0.88rem',
                    boxSizing: 'border-box',
                  }}
                />
                {validationError && (
                  <div style={{ color: '#dc2626', fontSize: '0.8rem', marginTop: '4px' }}>{validationError}</div>
                )}
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '4px', color: '#334155' }}>
                <div><strong>Người duyệt:</strong> {review.reviewerName || review.reviewedBy || '—'}</div>
                <div><strong>Thời điểm duyệt:</strong> {formatDateTime(review.reviewedAt)}</div>
                <div><strong>Ghi chú / Lý do:</strong> {review.reviewNote || 'Không có ghi chú'}</div>
              </div>
            )}
          </div>
        </div>
      )}
    </BaseModal>
  );
}
